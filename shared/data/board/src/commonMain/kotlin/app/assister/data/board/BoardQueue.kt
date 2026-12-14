@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.assister.data.board

import app.assister.core.database.DatabaseProfile
import app.assister.core.database.dao.BoardDao
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.core.database.entity.ColumnKindValue
import kotlin.time.Instant
import kotlinx.datetime.*
import kotlin.uuid.Uuid
import kotlinx.serialization.json.*

/** One profile graph owns one database. Never infer ownership from existing rows. */
internal class BoardQueue(private val dao: BoardDao, profile: DatabaseProfile) {
    private val cloud = profile as? DatabaseProfile.Cloud
    private val account = cloud?.let { Uuid.parse(it.accountId).toString() }
    private val workspace = cloud?.workspaceId?.let { Uuid.parse(it).toString() }

    suspend fun <T> write(inboxDeadline: Boolean? = null, action: suspend () -> T): T {
        if (account == null) return action()
        return compound { scope ->
            val start = dao.historyBoundary()
            val result = action()
            val rows = dao.actionHistory(start)
            if (rows.isNotEmpty()) {
                val packet = packet(checkNotNull(scope), rows, inboxDeadline)
                dao.insertActionPacket(packet)
                if (rows.size > 1) dao.rememberPacketHistory(packet.operationId, rows)
            }
            result
        }
    }

    /** Compound DAO methods already construct their own packets inside the write. */
    suspend fun <T> compound(action: suspend (Pair<String, String>?) -> T): T {
        if (account == null) return action(null)
        var result: Result<T>? = null
        dao.writeWithQueue {
            if (cloud?.signingOut?.value == true) throw kotlinx.coroutines.CancellationException("Profile signing out")
            result = Result.success(action(account to bind(account)))
        }
        return checkNotNull(result).getOrThrow()
    }

    private suspend fun bind(owner: String): String {
        val saved = dao.meta("sync.workspace")
        val target = workspace ?: saved ?: UNRESOLVED
        if (saved != null) check(saved == target)
        val previous = dao.meta("sync.account")
        if (previous != null) check(previous == owner)
        if (previous == null || (saved == null && workspace != null)) {
            check(!dao.hasForeignPackets(owner, target))
            dao.insertMetaIfAbsent("sync.account", owner)
            dao.insertMetaIfAbsent("sync.initial_history_boundary", dao.latestHistoryId().orEmpty())
            if (workspace != null) {
                bindStagedPackets(owner, workspace)
                dao.insertMetaIfAbsent("sync.workspace", workspace)
            }
        }
        return target
    }

    private suspend fun bindStagedPackets(owner: String, workspace: String) {
        while (true) {
            val batch = dao.unboundPackets(owner)
            if (batch.isEmpty()) break
            for (packet in batch) {
                val body = Json.parseToJsonElement(packet.payload).jsonObject
                val params = body.getValue("params").jsonObject
                check(params["p_workspace"] == JsonPrimitive(UNRESOLVED))
                check(params["p_operation"] == JsonPrimitive(packet.operationId))
                val bound = JsonObject(params + ("p_workspace" to JsonPrimitive(workspace)))
                val payload = JsonObject(body + ("params" to bound))
                check(dao.bindPacket(packet.sequence, workspace, payload.toString()) == 1)
            }
        }
    }

    suspend fun monday(at: Long): LocalDate {
        val pendingFrom = dao.meta("account_time_zone_pending_from")?.toLongOrNull()
        val pending = if (pendingFrom != null && at >= pendingFrom) dao.meta("account_time_zone_pending") else null
        val zone = pending ?: dao.meta("account_time_zone") ?: cloud?.initialTimeZone
        val date = Instant.fromEpochMilliseconds(at).toLocalDateTime(
            zone?.let(TimeZone::of) ?: app.assister.core.time.SystemAccountTimeZoneProvider().current(),
        ).date
        return date.minus(DatePeriod(days = date.dayOfWeek.isoDayNumber - 1))
    }

    private suspend fun packet(
        scope: Pair<String, String>, rows: List<OperationEntity>, inboxDeadline: Boolean?,
    ): SyncQueueEntity {
        val op = rows.first()
        val id = op.entityId
        val create = op.action == OperationAction.CREATE
        val delete = op.action == OperationAction.DELETE
        fun value(key: String) = rows.first { it.field == key }.value
        lateinit var method: Action
        val params = buildJsonObject {
            put("p_workspace", scope.second)
            put("p_operation", op.id)
            when (op.entityType) {
                EntityType.PROJECT -> when {
                    create -> {
                        method = Action.CREATE_PROJECT
                        val project = dao.projectSnapshot(id)
                        put("p_id", id)
                        put("p_name", project.name)
                        put("p_sort", project.sortKey)
                        put("p_color", project.color)
                        put("p_pinned", project.isPinned)
                        put("p_created", project.createdAt)
                        val columns = dao.orderedColumns(id)
                        putJsonArray("p_columns") {
                            columns.forEach { column ->
                                add(buildJsonObject {
                                    put("id", column.id)
                                    put("title", column.title)
                                    put("kind", column.kind)
                                    put("sort_key", column.sortKey)
                                })
                            }
                        }
                    }
                    delete -> {
                        method = Action.DELETE_PROJECT
                        put("p_project", id)
                    }
                    op.field == "archived_at" -> {
                        method = Action.SET_PROJECT_ARCHIVE
                        put("p_project", id)
                        put("p_archived_at", op.value?.toLong())
                    }
                    else -> {
                        method = Action.SET_PROJECT_FIELD
                        put("p_project", id)
                        put("p_field", op.field)
                        if (op.field == "is_pinned") put("p_value", op.value!!.toBooleanStrict())
                        else put("p_value", op.value)
                    }
                }
                EntityType.COLUMN -> if (create) {
                    method = Action.CREATE_COLUMN
                    val column = checkNotNull(dao.activeColumn(id))
                    put("p_id", id)
                    put("p_project", column.projectId)
                    put("p_title", column.title)
                    put("p_sort", column.sortKey)
                    put("p_created", column.createdAt)
                } else {
                    method = Action.SET_COLUMN_FIELD
                    put("p_column", id)
                    put("p_field", op.field)
                    put("p_value", op.value)
                }
                EntityType.CARD -> {
                    put("p_card", id)
                    val card = checkNotNull(dao.cardById(id))
                    method = when {
                        create -> {
                            put("p_column", card.columnId)
                            put("p_title", card.title)
                            put("p_sort", card.sortKey)
                            put("p_source", card.source)
                            put("p_created", card.createdAt)
                            put("p_date", card.deadline)
                            put("p_time", card.deadlineTime)
                            Action.CREATE_CARD
                        }
                        delete -> Action.DELETE_CARD
                        op.field == "deleted_at" -> {
                            put("p_delete_operation", checkNotNull(dao.latestDeletion(id)))
                            Action.RESTORE_DELETED_CARD
                        }
                        op.field == "is_done" -> {
                            put("p_done", card.isDone)
                            put("p_done_at", card.doneAt)
                            Action.SET_CARD_STATUS
                        }
                        op.field == "recurrence_id" -> {
                            put("p_enabled", card.recurrenceId != null)
                            Action.SET_CARD_RECURRENCE
                        }
                        op.field == "deadline" || op.field == "deadline_time" -> {
                            put("p_date", card.deadline)
                            put("p_time", card.deadlineTime)
                            Action.SET_CARD_DEADLINE
                        }
                        op.field == "column_id" || op.field == "sort_key" -> {
                            put("p_column", card.columnId)
                            put("p_sort", card.sortKey)
                            val kind = card.columnId?.let { dao.activeColumn(it)?.kind }
                            when (kind) {
                                ColumnKindValue.CURRENT_WEEK -> put("p_week", monday(op.createdAt).toString())
                                ColumnKindValue.NEXT_WEEK -> put("p_week", monday(op.createdAt).plus(DatePeriod(days = 7)).toString())
                            }
                            if (inboxDeadline != null) {
                                put("p_change_deadline", inboxDeadline)
                                put("p_date", card.deadline.takeIf { inboxDeadline })
                                put("p_time", card.deadlineTime.takeIf { inboxDeadline })
                                Action.MOVE_INBOX_CARD
                            } else Action.MOVE_CARD
                        }
                        else -> {
                            require(op.field == "title" || op.field == "description")
                            put("p_field", op.field)
                            put("p_value", op.value)
                            Action.SET_CARD_TEXT
                        }
                    }
                }
                EntityType.CARD_COMMENT -> {
                    method = Action.CREATE_COMMENT
                    put("p_id", id)
                    put("p_card", value("card_id"))
                    put("p_text", op.value)
                    put("p_created", op.createdAt)
                }
                EntityType.CHECKLIST_ITEM -> {
                    method = Action.CHECKLIST
                    put("p_item", id)
                    put("p_action", if (create || delete) op.action else op.field)
                    putJsonObject("p_payload") {
                        when {
                            create -> {
                                put("card_id", value("card_id"))
                                put("title", op.value)
                                put("sort_key", value("sort_key"))
                                put("is_done", value("is_done")!!.toBooleanStrict())
                                put("created_at", op.createdAt)
                            }
                            op.field == "is_done" -> put("value", op.value!!.toBooleanStrict())
                            !delete -> put("value", op.value)
                        }
                    }
                }
                EntityType.CARD_LINK -> {
                    method = Action.CARD_LINK
                    put("p_link", id)
                    put("p_action", if (create || delete) op.action else "edit")
                    val link = if (delete) null else dao.linkSnapshot(id)
                    putJsonObject("p_payload") {
                        if (link != null) {
                            put("title", link.title)
                            put("url", link.url)
                            if (create) {
                                put("card_id", link.cardId)
                                put("sort_key", link.sortKey)
                                put("created_at", link.createdAt)
                            }
                        }
                    }
                }
                EntityType.LABEL, EntityType.CARD_LABEL -> {
                    val link = dao.assignmentSnapshot(rows.first { it.entityType == EntityType.CARD_LABEL }.entityId)
                    put("p_link", link.id)
                    put("p_card", link.cardId)
                    put("p_label", link.labelId)
                    if (op.entityType == EntityType.LABEL) {
                        method = Action.CREATE_AND_ASSIGN_LABEL
                        put("p_name", op.value)
                        put("p_normalized", value("normalized_name"))
                        put("p_created", op.createdAt)
                    } else {
                        method = Action.ASSIGN_LABEL
                        put("p_assigned", link.deletedAt == null)
                    }
                }
                EntityType.ACCOUNT -> {
                    method = Action.SET_ACCOUNT_TIME_ZONE
                    put("p_current", value("account_time_zone"))
                    put("p_pending", value("account_time_zone_pending"))
                    put("p_pending_from", value("account_time_zone_pending_from")?.toLong())
                }
                else -> error("Unsupported sync action")
            }
        }
        val payload = buildJsonObject {
            put("rpc", "y01_${method.name.lowercase()}")
            put("params", params)
        }
        // Y01 requires a destination column. Preserve undo without sending an invalid move.
        val unsupported = method == Action.MOVE_CARD && params["p_column"] == JsonNull
        return SyncQueueEntity(
            operationId = op.id,
            accountId = scope.first,
            workspaceId = scope.second,
            protocolVersion = 1,
            payload = payload.toString(),
            state = if (unsupported) "rejected" else "pending",
            createdAt = op.createdAt,
            failureCode = if (unsupported) "unsupported_inbox_return" else null,
        )
    }

    private enum class Action {
        ASSIGN_LABEL,
        CARD_LINK,
        CHECKLIST,
        CREATE_AND_ASSIGN_LABEL,
        CREATE_CARD,
        CREATE_COLUMN,
        CREATE_COMMENT,
        CREATE_PROJECT,
        DELETE_CARD,
        DELETE_PROJECT,
        MOVE_CARD,
        MOVE_INBOX_CARD,
        RESTORE_DELETED_CARD,
        SET_ACCOUNT_TIME_ZONE,
        SET_CARD_DEADLINE,
        SET_CARD_RECURRENCE,
        SET_CARD_STATUS,
        SET_CARD_TEXT,
        SET_COLUMN_FIELD,
        SET_PROJECT_ARCHIVE,
        SET_PROJECT_FIELD,
    }

    private companion object {
        const val UNRESOLVED = "unresolved"
    }
}
