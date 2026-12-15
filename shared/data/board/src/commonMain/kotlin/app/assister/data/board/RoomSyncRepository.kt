package app.assister.data.board

import app.assister.core.auth.AccountController
import app.assister.core.auth.AccountStatus
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.CardConflictEntity
import app.assister.core.database.DatabaseProfile
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.core.database.entity.SyncSessionEntity
import app.assister.domain.api.model.*
import app.assister.domain.api.repository.SyncRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

@ContributesBinding(AppScope::class)
class RoomSyncRepository(
    database: AssisterDatabase,
    profile: DatabaseProfile,
    private val controller: AccountController,
    private val coordinator: ProfileSyncCoordinator,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
) : SyncRepository {
    private val download = database.syncDownloadDao()
    private val board = database.boardDao()
    private val queue = BoardQueue(board, profile)
    private val dao = database.syncQueueDao()
    private val cloud = profile as? DatabaseProfile.Cloud
    private val account = cloud?.let { Uuid.parse(it.accountId).toString() }
    private val workspace = cloud?.workspaceId?.let { Uuid.parse(it).toString() }
    private val spaces = combine(dao.observeMeta("sync.account"), dao.observeMeta("sync.workspace")) { owner, saved ->
        check(owner == null || owner == account)
        check(saved == null || workspace == null || workspace == saved)
        workspace ?: saved ?: "unresolved"
    }.distinctUntilChanged()

    private val automatic = dao.observeMeta("sync.automatic").map { it == "1" }.distinctUntilChanged()

    override suspend fun setAutomatic(enabled: Boolean) = withContext(dispatchers.io) {
        check(account != null)
        board.upsertMeta("sync.automatic", if (enabled) "1" else "0")
    }

    override suspend fun monitorAutomatic() {
        val owner = account ?: return
        val profile = cloud ?: return
        withContext(dispatchers.io) {
            combine(automatic, controller.status, spaces, profile.signingOut) { enabled, session, space, exiting ->
                val signedIn = (session as? AccountStatus.SignedIn)?.userId.equals(owner, true)
                space.takeIf { enabled && signedIn && !exiting && it != "unresolved" }
            }.distinctUntilChanged().collectLatest { space ->
                if (space != null) monitorRevisions(
                    pending = dao.pendingTail(owner, space),
                    signals = coordinator.signalsFor(owner),
                    changed = {
                        val cursor = board.meta("sync.download_revision")?.toLongOrNull()
                        cursor == null || coordinator.changed(owner, cursor)
                    },
                    exchange = ::synchronize,
                )
            }
        }
    }

    override fun status(): Flow<SyncStatus> {
        if (account == null) return flowOf(SyncStatus(local = true))
        val revisions = dao.observeMeta("sync.download_revision")
        return combine(controller.status, spaces, revisions, dao.observeMeta(IMPORT_KEY), automatic) { state, space, revision, transfer, enabled ->
            val session = (state as? AccountStatus.SignedIn)?.takeIf { it.userId.equals(account, true) }
            SyncStatus(false, session?.email, space != "unresolved", revision?.toLongOrNull(), transfer, enabled)
        }.distinctUntilChanged()
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun changes(): Flow<List<UnsentChange>> {
        if (account == null) return flowOf(emptyList())
        return spaces.flatMapLatest { space ->
            combine(dao.unsent(account, space), dao.conflicts(account, space)) { rows, conflicts ->
                val byId = conflicts.associateBy { it.operationId }
                val items = rows.map { it.summary() }
                // Each batch uses three IN clauses, including on SQLite builds limited to 999 parameters.
                val ids = items.flatMap { listOfNotNull(it.target, it.column, byId[it.change.id]?.columnId) }.distinct()
                val names = ids.chunked(300).flatMap { dao.objectNames(it) }.associate { it.id to it.title }
                items.map {
                    val change = it.describe(names)
                    val row = byId[change.id]
                    if (row != null && change.rejection == "week_closed") {
                        return@map change.copy(week = ClosedWeekConflict(
                            target = requireNotNull(row.targetWeek),
                            suggested = requireNotNull(row.suggestedWeek),
                            column = names[row.columnId] ?: "Текущая неделя",
                            seen = row.seen,
                        ))
                    }
                    if (row == null || change.rejection != "card_deleted") change else change.copy(
                        title = row.title,
                        conflict = DeletedCardConflict(row.proposed, row.deletedAt, row.seen, row.createdId != null),
                    )
                }
            }
        }.flowOn(dispatchers.io)
    }

    override suspend fun resolve(operationId: String, action: ConflictAction): ConflictResult = withContext(dispatchers.io) {
        // Keep both queue packets and the completion marker in the same Room transaction.
        queue.compound { scope ->
            val (owner, space) = checkNotNull(scope)
            val row = checkNotNull(dao.conflict(owner, space, operationId))
            if (row.targetWeek != null) return@compound resolveWeek(row, action)
            require(action !is ConflictAction.Move && action != ConflictAction.CancelMove)
            if (row.createdId != null) return@compound ConflictResult.Finished
            var created: String? = null
            if (action != ConflictAction.Close) {
                val text = checkNotNull(row.proposed)
                val column = row.columnId?.let { board.activeColumn(it)?.id }
                if (column == null && row.columnId != null && action != ConflictAction.CreateInInbox) {
                    return@compound ConflictResult.ConfirmInbox
                }
                val id = Uuid.random().toString()
                val now = clock.now().toEpochMilliseconds()
                val title = if (row.isTitle) text else row.title
                queue.write {
                    checkNotNull(board.addCommandCard(
                        id = id,
                        columnId = if (action == ConflictAction.CreateInInbox) null else column,
                        title = title,
                        deadline = null,
                        source = "manual",
                        now = now,
                        nextKey = SortKeys::after,
                    ))
                }
                if (!row.isTitle && text.isNotEmpty()) queue.write {
                    val op = OperationEntity(
                        id = Uuid.random().toString(),
                        entityType = EntityType.CARD,
                        entityId = id,
                        action = OperationAction.SET,
                        field = "description",
                        value = text,
                        createdAt = now,
                        syncedAt = null,
                    )
                    check(board.setCardDescription(id, text, now, op, allowInbox = true))
                }
                created = id
            }
            check(dao.finish(owner, space, operationId, created) == 1)
            ConflictResult.Finished
        }
    }

    private suspend fun resolveWeek(row: CardConflictEntity, action: ConflictAction): ConflictResult {
        val owner = row.account
        val space = row.workspace
        val operationId = row.operationId
        val packet = checkNotNull(dao.findByOperationId(operationId))
        if (packet.state == "resolved") return ConflictResult.Finished
        when (action) {
            ConflictAction.Close -> check(dao.finish(owner, space, operationId, null) == 1)
            ConflictAction.CancelMove -> check(dao.resolveWeek(owner, space, operationId) == 1)
            is ConflictAction.Move -> {
                val now = clock.now().toEpochMilliseconds()
                val week = maxOf(queue.monday(now).toString(), requireNotNull(row.suggestedWeek))
                if (week != action.week || week != row.suggestedWeek) {
                    dao.refreshWeek(operationId, week)
                    return ConflictResult.WeekChanged
                }
                val column = checkNotNull(board.activeColumn(checkNotNull(row.columnId)))
                val body = Json.decodeFromString<JsonObject>(packet.payload)
                val original = body.objectAt("params")
                check(column.kind == app.assister.core.database.entity.ColumnKindValue.CURRENT_WEEK)
                check(board.activeColumn(original.text("p_column"))?.projectId == column.projectId)
                val card = checkNotNull(download.card(row.cardId))
                check(card.deletedAt == null && card.archivedWeekStart == null)
                check((card.columnId == null) == (body.text("rpc") == "y01_move_inbox_card"))
                val id = Uuid.random().toString()
                val params = buildJsonObject {
                    original.forEach { (key, value) -> put(key, value) }
                    put("p_week", week)
                    put("p_column", column.id)
                    put("p_operation", id)
                    put("p_sort", SortKeys.after(board.lastCardSortKey(column.id)))
                }
                val payload = buildJsonObject {
                    put("rpc", body.text("rpc"))
                    put("params", params)
                }
                check(dao.resolveWeek(owner, space, operationId) == 1)
                board.insertActionPacket(packet.copy(
                    sequence = 0,
                    operationId = id,
                    payload = payload.toString(),
                    state = "pending",
                    createdAt = now,
                    failureCode = null,
                ))
                val projection = DownloadProjection(download, board, space, now)
                PendingDownloadEdits(download, projection, owner, space).replay()
                projection.refreshSearch()
            }
            else -> error("Invalid week action")
        }
        return ConflictResult.Finished
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun history(): Flow<List<SyncSession>> {
        if (account == null) return flowOf(emptyList())
        return spaces.flatMapLatest { space -> dao.history(account, space) }.map { rows ->
            rows.map { row ->
                SyncSession(
                    id = row.id,
                    finished = row.finished,
                    lastSuccess = row.lastSuccess,
                    accepted = row.accepted,
                    pending = row.pending,
                    rejected = row.rejected,
                    outcome = SyncOutcome.entries.firstOrNull { it.name == row.result } ?: SyncOutcome.InvalidResponse,
                    revision = row.revision,
                )
            }
        }
    }

    override suspend fun synchronize() = runSession(null)
    override suspend fun retry(operationId: String) { runSession(operationId) }

    private suspend fun runSession(id: String?) = coordinator.serialized { recordSession(id) }

    private suspend fun recordSession(id: String?) = withContext(dispatchers.io) {
        val owner = checkNotNull(account)
        val space = spaces.first()
        val report = if (id == null) coordinator.synchronize() else coordinator.retry(id)
        if (report.busy) return@withContext null
        val now = clock.now().toEpochMilliseconds()
        val outcome = report.outcome()
        dao.record(SyncSessionEntity(
            account = owner,
            workspace = space,
            finished = now,
            lastSuccess = now.takeIf { outcome == SyncOutcome.Success },
            accepted = report.accepted,
            pending = report.pending,
            rejected = report.rejected,
            result = outcome.name,
            revision = report.revision,
        ))
        outcome
    }
}

internal fun SyncReport.outcome() = when {
    failure != null -> SyncOutcome.valueOf(failure.name)
    retryUnavailable -> SyncOutcome.RetryUnavailable
    limitReached -> SyncOutcome.Limit
    rejected > 0 -> SyncOutcome.Rejected
    deferred > 0 -> SyncOutcome.Deferred
    else -> SyncOutcome.Success
}

private data class PacketSummary(val target: String?, val column: String?, val change: UnsentChange) {
    fun describe(names: Map<String, String>) = change.copy(
        title = names[target] ?: change.title,
        action = names[column]?.let { "Колонка → $it" } ?: change.action,
    )
}

private fun SyncQueueEntity.summary(): PacketSummary {
    val body = runCatching { Json.parseToJsonElement(payload).jsonObject }.getOrNull()
    val params = body?.get("params") as? JsonObject
    fun param(key: String) = (params?.get(key) as? JsonPrimitive)?.contentOrNull
    val rpc = (body?.get("rpc") as? JsonPrimitive)?.content
    val target = param("p_card") ?: param("p_id") ?: param("p_column") ?: param("p_project")
        ?: ((params?.get("p_payload") as? JsonObject)?.get("card_id") as? JsonPrimitive)?.contentOrNull
    val column = if (rpc == "y01_move_card" || rpc == "y01_move_inbox_card") param("p_column") else null
    val title = if (rpc == IMPORT_RPC) "Локальный профиль" else param("p_title") ?: param("p_name") ?: "Правка №$sequence"
    val action = when (rpc) {
        IMPORT_RPC -> "Перенос локальных проектов"
        "y01_create_project" -> "Создание проекта"
        "y01_create_card" -> "Создание карточки"
        "y01_create_column" -> "Создание колонки"
        "y01_create_comment" -> "Новый комментарий"
        "y01_set_card_status" -> if (param("p_done") == "true") "Статус → выполнена" else "Статус → открыта"
        "y01_set_card_text" -> if (param("p_field") == "title") "Изменение названия" else "Изменение описания"
        "y01_set_card_deadline" -> "Изменение срока"
        "y01_move_card", "y01_move_inbox_card" -> "Перемещение"
        "y01_set_project_archive" -> "Архив проекта"
        "y01_set_project_field" -> "Изменение проекта"
        "y01_set_column_field" -> "Изменение колонки"
        "y01_delete_card" -> "Удаление карточки"
        "y01_delete_project" -> "Удаление проекта"
        "y01_delete_column" -> "Удаление колонки"
        "y01_card_link" -> "Изменение ссылки"
        "y01_checklist" -> "Изменение чек-листа"
        "y01_assign_label", "y01_create_and_assign_label" -> "Изменение метки"
        "y01_set_card_recurrence", "y01_create_recurring_instance" -> "Повторение карточки"
        "y01_return_archived_card", "y01_restore_deleted_card" -> "Восстановление карточки"
        "y01_set_account_time_zone" -> "Изменение часового пояса"
        else -> "Локальное изменение"
    }
    val rejection = if (state == "rejected") failureCode ?: "unknown" else null
    return PacketSummary(target, column, UnsentChange(operationId, title, action, createdAt, rejection))
}
