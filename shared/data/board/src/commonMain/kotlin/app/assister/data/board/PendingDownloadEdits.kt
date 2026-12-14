package app.assister.data.board

import app.assister.core.database.dao.SyncDownloadDao
import app.assister.core.database.entity.CardCommentEntity
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.CardLabelEntity
import app.assister.core.database.entity.CardLinkEntity
import app.assister.core.database.entity.ChecklistItemEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.ColumnKindValue
import app.assister.core.database.entity.LabelEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.core.database.entity.SyncDownloadRow
import app.assister.core.database.entity.SyncQueueEntity
import kotlinx.serialization.json.JsonObject

/** Replays the target values of queued operations without creating more history or upload packets. */
internal class PendingDownloadEdits(
    private val dao: SyncDownloadDao,
    private val projection: DownloadProjection,
    private val account: String,
    private val workspace: String,
) {
    // When the server already has a label with this name it uses its own ID.
    private val labelAliases = mutableMapOf<String, String>()

    suspend fun replay() {
        var after = 0L
        while (true) {
            val packets = dao.pending(account, workspace, after, limit = 100)
            if (packets.isEmpty()) return
            for (packet in packets) apply(packet)
            after = packets.last().sequence
        }
    }

    private suspend fun apply(packet: SyncQueueEntity) {
        require(packet.protocolVersion == 1)
        val body = downloadJson.decodeFromString<JsonObject>(packet.payload)
        val params = body.objectAt("params")
        require(params.text("p_workspace") == workspace && params.text("p_operation") == packet.operationId)
        val at = packet.createdAt
        when (val rpc = body.text("rpc")) {
            IMPORT_RPC -> Unit // Only confirmed server rows may enter the cloud board.
            "y01_create_project" -> createProject(params, at)
            "y01_set_project_field", "y01_set_project_archive", "y01_delete_project" -> changeProject(rpc, params, at)
            "y01_create_column" -> createColumn(params, at)
            "y01_set_column_field" -> changeColumn(params, at)
            "y01_delete_column" -> deleteColumn(params, at)
            "y01_create_card" -> createCard(params, at)
            "y01_create_recurring_instance" -> createRecurringCard(params, at)
            "y01_restore_deleted_card" -> restoreCard(params, at)
            "y01_set_card_text", "y01_set_card_status", "y01_set_card_deadline", "y01_set_card_recurrence",
            "y01_move_card", "y01_move_inbox_card", "y01_return_archived_card", "y01_delete_card" -> changeCard(rpc, params, at)
            "y01_create_comment" -> createComment(params, at)
            "y01_checklist" -> checklist(params, at)
            "y01_card_link" -> cardLink(params, at)
            "y01_create_and_assign_label" -> createAndAssignLabel(params, at)
            "y01_assign_label" -> assignLabel(params, at, params.flag("p_assigned"))
            "y01_set_account_time_zone" -> projection.setTimeZone(
                current = params.text("p_current"),
                pending = params.optionalText("p_pending"),
                pendingFrom = params.optionalLong("p_pending_from"),
            )
            else -> throw IllegalArgumentException("Unknown queued operation")
        }
    }

    private suspend fun createProject(p: JsonObject, at: Long) {
        val id = p.text("p_id")
        if (dao.project(id) != null || serverKnows(DownloadEntity.PROJECT, id)) return
        val created = p.number("p_created")
        projection.putProject(
            ProjectEntity(id, p.text("p_name"), p.text("p_sort"), p.flag("p_pinned"), p.text("p_color"), created, at, null),
        )
        for (value in p.arrayAt("p_columns")) {
            val data = requireNotNull(value as? JsonObject)
            val column = data.text("id")
            if (dao.column(column) == null && !serverKnows(DownloadEntity.COLUMN, column)) {
                dao.put(ColumnEntity(column, id, data.text("title"), data.text("kind"), data.text("sort_key"), created, at, null))
            }
        }
    }

    private suspend fun changeProject(rpc: String, p: JsonObject, at: Long) {
        val row = liveProject(p.text("p_project")) ?: return
        when (rpc) {
            "y01_delete_project" -> if (row.archivedAt != null) projection.deleteProject(row, at)
            "y01_set_project_archive" -> projection.putProject(row.copy(archivedAt = p.optionalLong("p_archived_at"), updatedAt = at))
            else -> projection.putProject(
                when (p.text("p_field")) {
                    "color" -> row.copy(color = p.text("p_value"), updatedAt = at)
                    "is_pinned" -> row.copy(isPinned = p.flag("p_value"), updatedAt = at)
                    else -> throw IllegalArgumentException("Unknown project field")
                },
            )
        }
    }

    private suspend fun createColumn(p: JsonObject, at: Long) {
        val id = p.text("p_id")
        val project = liveProject(p.text("p_project")) ?: return
        if (project.archivedAt != null || dao.column(id) != null || serverKnows(DownloadEntity.COLUMN, id)) return
        dao.put(ColumnEntity(id, project.id, p.text("p_title"), ColumnKindValue.CUSTOM, p.text("p_sort"), p.number("p_created"), at, null))
    }

    private suspend fun changeColumn(p: JsonObject, at: Long) {
        val row = liveColumn(p.text("p_column")) ?: return
        dao.put(
            when (p.text("p_field")) {
                "title" -> row.copy(title = p.text("p_value"), updatedAt = at)
                "sort_key" -> row.copy(sortKey = p.text("p_value"), updatedAt = at)
                else -> throw IllegalArgumentException("Unknown column field")
            },
        )
    }

    private suspend fun deleteColumn(p: JsonObject, at: Long) {
        val column = liveColumn(p.text("p_column")) ?: return
        val target = liveColumn(p.text("p_target")) ?: return
        if (target.projectId != column.projectId || column.kind != ColumnKindValue.CUSTOM || target.kind != ColumnKindValue.LATER) return
        val moves = p.arrayAt("p_moves").associate { value ->
            val move = requireNotNull(value as? JsonObject)
            move.text("id") to move.text("sort_key")
        }
        val cards = dao.cardsInColumn(column.id)
        // Another device may have moved a card or added a new one. Only replay the whole known move.
        if (cards.any { it.id !in moves }) return
        for (card in cards) projection.putCard(card.copy(columnId = target.id, sortKey = moves.getValue(card.id), updatedAt = at))
        dao.put(column.copy(deletedAt = at, updatedAt = at))
    }

    private suspend fun createCard(p: JsonObject, at: Long) {
        val id = p.text("p_card")
        val column = p.optionalText("p_column")
        if (column != null && liveColumn(column) == null) return
        if (dao.card(id) != null || serverKnows(DownloadEntity.CARD, id)) return
        projection.putCard(
            newCard(
                id = id,
                column = column,
                title = p.text("p_title"),
                description = "",
                sortKey = p.text("p_sort"),
                deadline = p.optionalText("p_date"),
                deadlineTime = p.optionalText("p_time"),
                source = p.text("p_source"),
                created = p.number("p_created"),
                at = at,
            ),
        )
    }

    private suspend fun createRecurringCard(p: JsonObject, at: Long) {
        val data = p.objectAt("p_snapshot")
        val id = data.text("id")
        val template = p.text("p_template")
        val week = p.text("p_week")
        val column = data.text("column_id")
        if (liveCard(template) == null || liveColumn(column) == null || dao.recurringCard(template, week) != null ||
            dao.card(id) != null || serverKnows(DownloadEntity.CARD, id)
        ) return
        val created = data.number("created_at")
        projection.putCard(
            newCard(
                id = id,
                column = column,
                title = data.text("title"),
                description = data.text("description"),
                sortKey = data.text("sort_key"),
                deadline = data.optionalText("deadline"),
                deadlineTime = data.optionalText("deadline_time"),
                source = data.text("source"),
                created = created,
                at = at,
            ).copy(recurrenceId = template, recurrenceWeekStart = week),
        )
        for (value in p.arrayAt("p_items")) {
            val item = requireNotNull(value as? JsonObject)
            val itemId = item.text("id")
            if (dao.item(itemId) == null && !serverKnows(DownloadEntity.CHECKLIST_ITEM, itemId)) {
                dao.put(ChecklistItemEntity(itemId, id, item.text("title"), item.text("sort_key"), false, created, at, null))
            }
        }
    }

    private fun newCard(
        id: String, column: String?, title: String, description: String, sortKey: String,
        deadline: String?, deadlineTime: String?, source: String, created: Long, at: Long,
    ) = CardEntity(
        id = id,
        columnId = column,
        title = title,
        description = description,
        sortKey = sortKey,
        isDone = false,
        doneAt = null,
        deadline = deadline,
        deadlineTime = deadlineTime,
        carryCount = 0,
        archivedWeekStart = null,
        createdAt = created,
        updatedAt = at,
        deletedAt = null,
        source = source,
    )

    private suspend fun changeCard(rpc: String, p: JsonObject, at: Long) {
        val row = liveCard(p.text("p_card")) ?: return
        val updated = when (rpc) {
            "y01_set_card_text" -> when (p.text("p_field")) {
                "title" -> row.copy(title = p.text("p_value"))
                "description" -> row.copy(description = p.text("p_value"))
                else -> throw IllegalArgumentException("Unknown card field")
            }
            "y01_set_card_status" -> row.copy(isDone = p.flag("p_done"), doneAt = p.optionalLong("p_done_at"))
            "y01_set_card_deadline" -> row.copy(deadline = p.optionalText("p_date"), deadlineTime = p.optionalText("p_time"))
            "y01_set_card_recurrence" -> row.copy(recurrenceId = row.id.takeIf { p.flag("p_enabled") })
            "y01_move_card", "y01_move_inbox_card" -> moveCard(row, p, rpc == "y01_move_inbox_card") ?: return
            "y01_return_archived_card" -> returnArchivedCard(row, p) ?: return
            "y01_delete_card" -> row.copy(deletedAt = at)
            else -> throw IllegalArgumentException("Unknown card operation")
        }
        projection.putCard(updated.copy(updatedAt = at))
    }

    private suspend fun moveCard(row: CardEntity, p: JsonObject, fromInbox: Boolean): CardEntity? {
        if (row.archivedWeekStart != null) return null
        val target = liveColumn(p.text("p_column")) ?: return null
        if (fromInbox && row.columnId != null && row.columnId != target.id) return null
        if (!fromInbox && row.columnId?.let { liveColumn(it)?.projectId } != target.projectId) return null
        val moved = row.copy(columnId = target.id, sortKey = p.text("p_sort"))
        return if (fromInbox && p.flag("p_change_deadline")) {
            moved.copy(deadline = p.optionalText("p_date"), deadlineTime = p.optionalText("p_time"))
        } else moved
    }

    private suspend fun returnArchivedCard(row: CardEntity, p: JsonObject): CardEntity? {
        if (row.archivedWeekStart != p.text("p_expected_week")) return null
        val sourceId = row.columnId
        val targetId = p.optionalText("p_target")
        if (sourceId == null) {
            if (targetId != null) return null
        } else {
            val source = liveColumn(sourceId) ?: return null
            val target = targetId?.let { liveColumn(it) } ?: return null
            if (target.projectId != source.projectId || target.kind != ColumnKindValue.CURRENT_WEEK ||
                liveProject(source.projectId)?.archivedAt != null
            ) return null
        }
        return row.copy(
            columnId = targetId,
            sortKey = p.text("p_sort_key"),
            isDone = false,
            doneAt = null,
            archivedWeekStart = null,
            archivedSortKey = null,
        )
    }

    private suspend fun restoreCard(p: JsonObject, at: Long) {
        val id = p.text("p_card")
        val row = dao.card(id)?.takeIf { it.deletedAt != null } ?: return
        if (row.columnId?.let { liveColumn(it) == null } == true) return
        val deleted = dao.row(SyncDownloadRow.SERVER, DownloadEntity.CARD.wireName, id)
        if (deleted?.isDeleted == true && deleted.operationId != p.text("p_delete_operation")) return
        projection.putCard(row.copy(deletedAt = null, updatedAt = at))
    }

    private suspend fun createComment(p: JsonObject, at: Long) {
        val id = p.text("p_id")
        val card = p.text("p_card")
        if (liveCard(card) == null || dao.comment(id) != null || serverKnows(DownloadEntity.COMMENT, id)) return
        dao.put(CardCommentEntity(id, card, p.text("p_text"), account, p.number("p_created"), at, null))
    }

    private suspend fun checklist(p: JsonObject, at: Long) {
        val id = p.text("p_item")
        val action = p.text("p_action")
        val data = p.objectAt("p_payload")
        val existing = dao.item(id)
        if (action == "create") {
            val card = data.text("card_id")
            if (existing != null || liveCard(card) == null || serverKnows(DownloadEntity.CHECKLIST_ITEM, id)) return
            dao.put(ChecklistItemEntity(id, card, data.text("title"), data.text("sort_key"), data.flag("is_done"), data.number("created_at"), at, null))
            return
        }
        if (existing == null || existing.deletedAt != null || liveCard(existing.cardId) == null) return
        dao.put(
            when (action) {
                "title" -> existing.copy(title = data.text("value"), updatedAt = at)
                "sort_key" -> existing.copy(sortKey = data.text("value"), updatedAt = at)
                "is_done" -> existing.copy(isDone = data.flag("value"), updatedAt = at)
                "delete" -> existing.copy(deletedAt = at, updatedAt = at)
                else -> throw IllegalArgumentException("Unknown checklist action")
            },
        )
    }

    private suspend fun cardLink(p: JsonObject, at: Long) {
        val id = p.text("p_link")
        val data = p.objectAt("p_payload")
        val existing = dao.link(id)
        val action = p.text("p_action")
        if (action == "create") {
            val card = data.text("card_id")
            if (existing != null || liveCard(card) == null || serverKnows(DownloadEntity.CARD_LINK, id)) return
            dao.put(CardLinkEntity(id, card, data.text("title"), data.text("url"), data.text("sort_key"), data.number("created_at"), at, null))
            return
        }
        if (existing == null || existing.deletedAt != null || liveCard(existing.cardId) == null) return
        dao.put(
            when (action) {
                "edit" -> existing.copy(title = data.text("title"), url = data.text("url"), updatedAt = at)
                "delete" -> existing.copy(deletedAt = at, updatedAt = at)
                else -> throw IllegalArgumentException("Unknown link action")
            },
        )
    }

    private suspend fun createAndAssignLabel(p: JsonObject, at: Long) {
        if (liveCard(p.text("p_card")) == null) return
        val id = p.text("p_label")
        val name = p.text("p_normalized")
        val existing = dao.labelByName(name)
        if (existing != null) {
            labelAliases[id] = existing.id
        } else if (dao.label(id) == null && !serverKnows(DownloadEntity.LABEL, id)) {
            dao.put(LabelEntity(id, p.text("p_name"), name, p.number("p_created"), at, null))
        }
        assignLabel(p, at, assigned = true)
    }

    private suspend fun assignLabel(p: JsonObject, at: Long, assigned: Boolean) {
        val card = p.text("p_card")
        val requested = p.text("p_label")
        val label = resolvedLabel(requested)
        if (liveCard(card) == null || dao.label(label)?.takeIf { it.deletedAt == null } == null) return
        val row = dao.assignmentByPair(card, label)
        if (row != null) {
            dao.put(row.copy(deletedAt = if (assigned) null else row.deletedAt ?: at, updatedAt = at))
        } else if (assigned) {
            val id = p.text("p_link")
            if (serverKnows(DownloadEntity.CARD_LABEL, id)) return
            val local = dao.assignment(id)
            if (local == null) {
                dao.put(CardLabelEntity(id, card, label, p["p_created"]?.let { p.number("p_created") } ?: at, at, null))
            } else if (local.cardId == card && local.labelId == requested && label != requested) {
                dao.put(local.copy(labelId = label, deletedAt = null, updatedAt = at))
            }
        }
    }

    private suspend fun resolvedLabel(requested: String): String {
        labelAliases[requested]?.let { return it }
        if (dao.label(requested) != null) return requested
        val saved = dao.row(SyncDownloadRow.LEGACY, DownloadEntity.LABEL.wireName, requested)?.data ?: return requested
        val old = downloadJson.decodeFromString<LabelEntity>(saved)
        val current = dao.labelByName(old.normalizedName) ?: return requested
        labelAliases[requested] = current.id
        return current.id
    }

    private suspend fun liveProject(id: String): ProjectEntity? = dao.project(id)?.takeIf { it.deletedAt == null }

    private suspend fun liveColumn(id: String): ColumnEntity? {
        val column = dao.column(id)?.takeIf { it.deletedAt == null } ?: return null
        return column.takeIf { liveProject(column.projectId) != null }
    }

    private suspend fun liveCard(id: String): CardEntity? {
        val card = dao.card(id)?.takeIf { it.deletedAt == null } ?: return null
        val column = card.columnId
        return card.takeIf { column == null || liveColumn(column) != null }
    }

    private suspend fun serverKnows(entity: DownloadEntity, id: String): Boolean =
        dao.row(SyncDownloadRow.SERVER, entity.wireName, id) != null
}
