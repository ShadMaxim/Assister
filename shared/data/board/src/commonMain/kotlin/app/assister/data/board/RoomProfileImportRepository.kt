package app.assister.data.board

import app.assister.core.auth.AccountController
import app.assister.core.auth.AccountStatus
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import app.assister.core.database.buildAssisterDatabase
import app.assister.core.database.dao.ProfileExportData
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.core.platform.AppDirectories
import app.assister.domain.api.model.ImportAction
import app.assister.domain.api.model.ImportResult
import app.assister.domain.api.repository.ProfileImportRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

internal const val IMPORT_RPC = "h07_import_profile"
internal const val IMPORT_KEY = "sync.h07.operation"

// Owned by one profile's sync store. No persistent copy until explicit confirmation.
@ContributesBinding(AppScope::class)
class RoomProfileImportRepository(
    database: AssisterDatabase,
    profile: DatabaseProfile,
    private val directories: AppDirectories,
    private val controller: AccountController,
    private val dispatchers: AppDispatchers,
    private val clock: Clock,
) : ProfileImportRepository {
    private val board = database.boardDao()
    private val queue = BoardQueue(board, profile)
    private val cloud = profile as? DatabaseProfile.Cloud
    private val lock = Mutex()
    private var draft: SyncQueueEntity? = null

    override suspend fun prepare(action: ImportAction): ImportResult = withContext(dispatchers.io) {
        lock.withLock {
            when (action) {
                ImportAction.Preview -> preview()
                ImportAction.DiscardRejected -> {
                    queue.compound { scope ->
                        val (account, workspace) = checkNotNull(scope)
                        checkOwner(account)
                        val id = checkNotNull(board.meta(IMPORT_KEY))
                        check(board.discardRejectedImport(account, workspace, id) == 1)
                        board.saveMetas(mapOf(IMPORT_KEY to null), emptyList())
                    }
                    ImportResult.Cancelled
                }
                ImportAction.Cancel -> {
                    draft = null
                    ImportResult.Cancelled
                }
                ImportAction.Confirm -> {
                    val packet = checkNotNull(draft)
                    queue.compound { scope ->
                        check(scope == (packet.accountId to packet.workspaceId))
                        checkOwner(packet.accountId)
                        check(board.meta(IMPORT_KEY) == null)
                        board.insertActionPacket(packet)
                        board.upsertMeta(IMPORT_KEY, packet.operationId)
                    }
                    draft = null
                    ImportResult.Queued
                }
            }
        }
    }

    private fun checkOwner(account: String) {
        val session = controller.status.value as? AccountStatus.SignedIn
        check(session != null && session.userId.equals(account, ignoreCase = true))
    }

    private suspend fun preview(): ImportResult {
        draft = null
        val account = Uuid.parse(checkNotNull(cloud).accountId).toString()
        checkOwner(account)
        val workspace = Uuid.parse(checkNotNull(cloud.workspaceId ?: board.meta("sync.workspace"))).toString()
        check(board.meta(IMPORT_KEY) == null)
        check(directories.databaseFile != directories.cloudDatabaseFile(account))
        val local = buildAssisterDatabase(directories.databaseFile, dispatchers.io)
        val data = try {
            local.profileExportDao().snapshot()
        } finally {
            local.close()
        }
        if (data.projects.isEmpty() && data.cards.isEmpty() && data.weeks.isEmpty()) return ImportResult.Empty
        val operation = Uuid.random().toString()
        val payload = buildJsonObject {
            put("rpc", IMPORT_RPC)
            putJsonObject("params") {
                put("p_workspace", workspace)
                put("p_operation", operation)
                put("p_snapshot", data.importSnapshot())
            }
        }
        checkOwner(account)
        draft = SyncQueueEntity(
            operationId = operation,
            accountId = account,
            workspaceId = workspace,
            protocolVersion = 1,
            payload = payload.toString(),
            state = "pending",
            createdAt = clock.now().toEpochMilliseconds(),
        )
        return ImportResult.Preview(data.projects.map { it.name }, data.cards.size, data.weeks.size)
    }
}

// Use the download wire format, preserving source IDs, ordering, recurrence and epoch milliseconds.
// Export DAO may also return children belonging to a deleted card.
internal fun ProfileExportData.importSnapshot(): JsonObject {
    val live = cards.mapTo(hashSetOf()) { it.id }
    val tags = labels.mapTo(hashSetOf()) { it.id }
    return buildJsonObject {
        put("projects", downloadJson.encodeToJsonElement(projects))
        put("board_columns", downloadJson.encodeToJsonElement(columns))
        put("cards", downloadJson.encodeToJsonElement(cards))
        put("checklist_items", downloadJson.encodeToJsonElement(checklistItems.filter { it.cardId in live }))
        put("labels", downloadJson.encodeToJsonElement(labels))
        put("card_labels", downloadJson.encodeToJsonElement(cardLabels.filter { it.cardId in live && it.labelId in tags }))
        put("card_links", downloadJson.encodeToJsonElement(links.filter { it.cardId in live }))
        put("card_comments", downloadJson.encodeToJsonElement(comments.filter { it.cardId in live }))
        put("closed_weeks", downloadJson.encodeToJsonElement(weeks))
        put("closed_week_projects", downloadJson.encodeToJsonElement(weekProjects))
        put("week_summary_cards", downloadJson.encodeToJsonElement(weekCards))
    }
}
