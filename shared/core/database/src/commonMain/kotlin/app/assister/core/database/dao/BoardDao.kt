@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.assister.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import app.assister.core.database.entity.WeekSummaryCardEntity
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ChecklistItemEntity
import app.assister.core.database.entity.CardSourceValue
import app.assister.core.database.entity.ClosedWeekEntity
import app.assister.core.database.entity.ClosedWeekProjectEntity
import app.assister.core.database.entity.UndoActionEntity
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import kotlin.uuid.Uuid
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.MetaEntity
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.core.database.entity.SearchIndexEntity
import app.assister.core.database.entity.SearchKindValue
import app.assister.core.database.search.SearchText
import kotlinx.coroutines.flow.Flow

private const val NEXT_COLUMN_ID = """
    SELECT candidate.id FROM board_columns AS candidate
    WHERE candidate.project_id = board_columns.project_id AND candidate.deleted_at IS NULL
        AND (candidate.sort_key, candidate.id) > (board_columns.sort_key, board_columns.id)
    ORDER BY candidate.sort_key, candidate.id LIMIT 1
"""

/** Exact target position produced by a local column deletion. */
data class ColumnDeletionMove(val cardId: String, val sortKey: String)

@Dao
abstract class BoardDao {
    /** Граница одного вызова репозитория. Все вложенные DAO используют ту же транзакцию Room. */
    @Transaction
    open suspend fun writeWithQueue(write: suspend () -> Unit) = write()

    @Query("SELECT id FROM operations ORDER BY rowid DESC LIMIT 1")
    abstract suspend fun latestHistoryId(): String?

    // A single packet can represent multiple local history entries. Keep their exact IDs until acknowledgement.
    open suspend fun rememberPacketHistory(operationId: String, rows: List<OperationEntity>) {
        upsertMeta("sync.history.$operationId", rows.joinToString(",") { it.id })
    }

    // rowid нужен только внутри одной транзакции. Для постоянной границы сохраняем ID.
    @Query("SELECT COALESCE(MAX(rowid), 0) FROM operations")
    abstract suspend fun historyBoundary(): Long

    @Query("SELECT * FROM operations WHERE rowid > :boundary ORDER BY rowid")
    abstract suspend fun actionHistory(boundary: Long): List<OperationEntity>

    @Query("SELECT id FROM operations WHERE entity_type = 'card' AND entity_id = :card AND action = 'delete' ORDER BY rowid DESC LIMIT 1")
    abstract suspend fun latestDeletion(card: String): String?

    @Query("SELECT * FROM projects WHERE id = :id")
    abstract suspend fun projectSnapshot(id: String): ProjectEntity

    @Query("SELECT * FROM card_links WHERE id = :id")
    abstract suspend fun linkSnapshot(id: String): app.assister.core.database.entity.CardLinkEntity

    @Query("SELECT * FROM card_labels WHERE id = :id")
    abstract suspend fun assignmentSnapshot(id: String): app.assister.core.database.entity.CardLabelEntity

    @Insert
    abstract suspend fun insertActionPacket(packet: SyncQueueEntity)

    @Query("""
        DELETE FROM sync_queue WHERE operation_id = :operation AND account_id = :account
        AND workspace_id = :workspace AND state = 'rejected'
        AND operation_id = (SELECT value FROM meta WHERE key = 'sync.h07.operation')
    """)
    abstract suspend fun discardRejectedImport(account: String, workspace: String, operation: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM sync_queue WHERE account_id != :account OR (workspace_id != :workspace AND workspace_id != 'unresolved'))")
    abstract suspend fun hasForeignPackets(account: String, workspace: String): Boolean

    @Query("SELECT operation_id FROM sync_queue WHERE account_id = :account AND state IN ('pending','rejected')")
    abstract suspend fun deletionIds(account: String): List<String>

    @Query("SELECT * FROM sync_queue WHERE account_id = :account AND workspace_id = 'unresolved' ORDER BY sequence LIMIT 100")
    abstract suspend fun unboundPackets(account: String): List<SyncQueueEntity>

    @Query("UPDATE sync_queue SET workspace_id = :workspace, payload = :payload WHERE sequence = :number AND workspace_id = 'unresolved' AND (state = 'pending' OR failure_code = 'unsupported_inbox_return')")
    abstract suspend fun bindPacket(number: Long, workspace: String, payload: String): Int

    @Insert
    protected abstract suspend fun insertColumnDeletePacket(packet: SyncQueueEntity)

    @Insert
    protected abstract suspend fun insertRecurringSyncPacket(packet: SyncQueueEntity)

    @Insert
    protected abstract suspend fun insertArchivedReturnSyncPacket(packet: SyncQueueEntity)


    @Query("SELECT * FROM projects WHERE deleted_at IS NULL AND archived_at IS NULL ORDER BY is_pinned DESC, sort_key, id")
    abstract fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE deleted_at IS NULL AND archived_at IS NOT NULL ORDER BY archived_at DESC, id")
    abstract fun observeArchivedProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId AND deleted_at IS NULL AND archived_at IS NULL")
    abstract fun observeProject(projectId: String): Flow<ProjectEntity?>

    @Query(
        "SELECT board_columns.* FROM board_columns JOIN projects ON projects.id = board_columns.project_id " +
            "WHERE board_columns.project_id = :projectId AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL " +
            "AND (:includeArchivedProject OR projects.archived_at IS NULL) ORDER BY board_columns.sort_key, board_columns.id",
    )
    abstract fun observeColumns(projectId: String, includeArchivedProject: Boolean = true): Flow<List<ColumnEntity>>

    /** Карточки на доске проекта: без удалённых и без ушедших в архив. */
    @Query(
        "SELECT cards.* FROM cards JOIN board_columns ON board_columns.id = cards.column_id JOIN projects ON projects.id = board_columns.project_id " +
            "WHERE board_columns.project_id = :projectId AND projects.deleted_at IS NULL AND board_columns.deleted_at IS NULL AND cards.deleted_at IS NULL " +
            "AND cards.archived_week_start IS NULL ORDER BY cards.sort_key, cards.id",
    )
    abstract fun observeCards(projectId: String): Flow<List<CardEntity>>

    /** Активные задачи с дедлайном из проектов и «Входящих». */
    @Query(
        "SELECT cards.* FROM cards LEFT JOIN board_columns ON board_columns.id = cards.column_id " +
            "LEFT JOIN projects ON projects.id = board_columns.project_id " +
            "WHERE cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND cards.is_done = 0 " +
            "AND cards.deadline IS NOT NULL AND (cards.column_id IS NULL OR " +
            "(board_columns.deleted_at IS NULL AND projects.id IS NOT NULL AND projects.deleted_at IS NULL AND projects.archived_at IS NULL))",
    )
    abstract fun observeReminderCards(): Flow<List<CardEntity>>

    /** Операции карточек доски проекта и закрытия недель — источник хронологии карточки (C09). */
    @Query(
        "SELECT * FROM operations WHERE entity_type = 'week' OR (entity_type = 'card' AND id NOT IN " +
            "(SELECT operation_id FROM sync_queue WHERE failure_code='week_closed') AND entity_id IN (SELECT cards.id FROM cards " +
            "JOIN board_columns ON board_columns.id = cards.column_id WHERE board_columns.project_id = :projectId " +
            "AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL)) ORDER BY created_at, id",
    )
    abstract fun observeProjectCardHistory(projectId: String): Flow<List<OperationEntity>>

    /** Все колонки, включая удалённые: названия для хронологии. */
    @Query("SELECT * FROM board_columns")
    abstract fun observeAllColumns(): Flow<List<ColumnEntity>>

    /**
     * Карточки колонки «Текущая неделя» всех активных проектов для «Моей недели» (U01): порядок проектов как в
     * боковой панели, карточек — как на доске. Счётчики чек-листа и комментариев считаются здесь же.
     */
    @Query(
        "SELECT cards.id AS cardId, cards.title AS title, cards.is_done AS isDone, cards.deadline AS deadline, cards.deadline_time AS deadlineTime, cards.carry_count AS carryCount, " +
            "projects.id AS projectId, projects.name AS projectName, projects.color AS projectColor, " +
            "(SELECT COUNT(*) FROM checklist_items WHERE checklist_items.card_id = cards.id AND checklist_items.deleted_at IS NULL) AS checklistTotal, " +
            "(SELECT COUNT(*) FROM checklist_items WHERE checklist_items.card_id = cards.id AND checklist_items.deleted_at IS NULL AND checklist_items.is_done = 1) AS checklistDone, " +
            "(SELECT COUNT(*) FROM card_comments WHERE card_comments.card_id = cards.id AND card_comments.deleted_at IS NULL) AS commentCount " +
            "FROM cards JOIN board_columns ON board_columns.id = cards.column_id JOIN projects ON projects.id = board_columns.project_id " +
            "WHERE board_columns.kind = 'current_week' AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL AND projects.archived_at IS NULL " +
            "AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL " +
            "ORDER BY projects.is_pinned DESC, projects.sort_key, projects.id, cards.sort_key, cards.id",
    )
    abstract fun observeMyWeek(): Flow<List<MyWeekRow>>

    @Query("SELECT sort_key FROM projects ORDER BY sort_key DESC LIMIT 1")
    abstract suspend fun lastProjectSortKey(): String?

    @Query("SELECT sort_key FROM board_columns WHERE project_id = :projectId ORDER BY sort_key DESC LIMIT 1")
    abstract suspend fun lastColumnSortKey(projectId: String): String?

    @Query("SELECT sort_key FROM cards WHERE column_id = :columnId ORDER BY sort_key DESC LIMIT 1")
    abstract suspend fun lastCardSortKey(columnId: String): String?

    @Query("SELECT COUNT(*) FROM projects")
    abstract suspend fun projectCount(): Int

    @Query("SELECT * FROM operations WHERE entity_id = :entityId ORDER BY created_at, id")
    abstract suspend fun operationsFor(entityId: String): List<OperationEntity>

    @Query("SELECT value FROM meta WHERE key = :key")
    abstract suspend fun meta(key: String): String?

    @Query("SELECT value FROM meta WHERE key = :key")
    abstract fun observeMeta(key: String): Flow<String?>

    @Query("INSERT INTO meta (key, value) VALUES (:key, :value) ON CONFLICT(key) DO UPDATE SET value = excluded.value")
    abstract suspend fun upsertMeta(key: String, value: String)

    // Перенос из «Входящих» показывает уведомление на своём экране по ID из транзакции.
    @Query("SELECT undo_actions.*, cards.title AS display_title, COALESCE(projects.name, '') AS display_project, COALESCE(board_columns.title, '') AS display_column FROM undo_actions JOIN cards ON cards.id = undo_actions.card_id LEFT JOIN board_columns ON board_columns.id = cards.column_id LEFT JOIN projects ON projects.id = board_columns.project_id WHERE undo_actions.consumed_at IS NULL AND undo_actions.invalidated_at IS NULL AND NOT (undo_actions.kind = 'move' AND undo_actions.previous_column_id IS NULL) ORDER BY undo_actions.id DESC LIMIT 1")
    abstract fun observeLatestUndoDisplay(): Flow<UndoDisplayRow?>

    @Query("SELECT * FROM undo_actions WHERE id = :id")
    protected abstract suspend fun undoById(id: Long): UndoActionEntity?

    @Query("UPDATE undo_actions SET invalidated_at = :now WHERE card_id = :cardId AND consumed_at IS NULL AND invalidated_at IS NULL AND (kind = :kind OR kind = 'voice_create' OR kind = 'create')")
    protected abstract suspend fun invalidateUndo(cardId: String, kind: String, now: Long)

    @Query("UPDATE undo_actions SET invalidated_at = :now WHERE card_id = :cardId AND consumed_at IS NULL AND invalidated_at IS NULL")
    protected abstract suspend fun invalidateAllUndo(cardId: String, now: Long)

    @Query("UPDATE undo_actions SET consumed_at = :now WHERE id = :id AND consumed_at IS NULL AND invalidated_at IS NULL")
    protected abstract suspend fun consumeUndo(id: Long, now: Long): Int

    @Insert protected abstract suspend fun insertUndo(action: UndoActionEntity): Long

    @Query("SELECT COUNT(*) FROM cards WHERE column_id IS :columnId AND sort_key = :key AND deleted_at IS NULL AND id != :exceptId")
    protected abstract suspend fun cardsAtKey(columnId: String?, key: String, exceptId: String): Int

    @Query("SELECT (SELECT COUNT(*) FROM checklist_items WHERE card_id = :cardId) + (SELECT COUNT(*) FROM card_comments WHERE card_id = :cardId) + (SELECT COUNT(*) FROM card_links WHERE card_id = :cardId) + (SELECT COUNT(*) FROM card_labels WHERE card_id = :cardId)")
    protected abstract suspend fun relatedRecordCount(cardId: String): Int

    @Query("UPDATE cards SET deleted_at = NULL, updated_at = :now WHERE id = :cardId AND deleted_at IS NOT NULL")
    protected abstract suspend fun restoreDeletedCard(cardId: String, now: Long): Int

    private fun undoSnapshot(kind: String, before: CardEntity, after: CardEntity, now: Long) = UndoActionEntity(
        cardId = before.id,
        kind = kind,
        previousColumnId = before.columnId,
        previousSortKey = before.sortKey,
        previousDone = before.isDone,
        previousDoneAt = before.doneAt,
        expectedColumnId = after.columnId,
        expectedSortKey = after.sortKey,
        expectedDone = after.isDone,
        expectedDoneAt = after.doneAt,
        expectedDeletedAt = after.deletedAt,
        createdAt = now,
        consumedAt = null,
        invalidatedAt = null,
    )

    private fun cardOperation(cardId: String, field: String?, value: String?, now: Long, action: String = OperationAction.SET) =
        OperationEntity(Uuid.random().toString(), EntityType.CARD, cardId, action, field, value, now, null)

    /** Результат: applied, already_undone, conflict или unavailable. */
    @Transaction
    open suspend fun undoAction(id: Long, now: Long): String {
        val undo = undoById(id) ?: return "unavailable"
        if (undo.consumedAt != null) return "already_undone"
        if (undo.invalidatedAt != null) return "conflict"
        val card = availableCardIncludingDeleted(undo.cardId) ?: return "unavailable"
        when (undo.kind) {
            "move" -> {
                val column = card.columnId?.let { activeColumn(it) } ?: return "unavailable"
                if (card.deletedAt != null || card.archivedWeekStart != null || card.columnId != undo.expectedColumnId || card.sortKey != undo.expectedSortKey) return "conflict"
                val previousColumn = undo.previousColumnId
                val previousKey = undo.previousSortKey ?: return "conflict"
                if (previousColumn != null) {
                    val target = activeColumn(previousColumn) ?: return "unavailable"
                    if (column.projectId != target.projectId) return "conflict"
                }
                if (cardsAtKey(previousColumn, previousKey, card.id) != 0) return "conflict"
                updateCardPosition(card.id, previousColumn, previousKey, now)
                val ops = buildList {
                    if (card.columnId != previousColumn) add(cardOperation(card.id, "column_id", previousColumn, now))
                    add(cardOperation(card.id, "sort_key", previousKey, now))
                }
                insertOperations(ops)
            }
            "status" -> {
                if (card.deletedAt != null || card.archivedWeekStart != null || card.isDone != undo.expectedDone || card.doneAt != undo.expectedDoneAt) return "conflict"
                val previous = undo.previousDone ?: return "conflict"
                updateCardDone(card.id, previous, undo.previousDoneAt, now)
                insertOperations(listOf(cardOperation(card.id, "is_done", previous.toString(), now),
                    cardOperation(card.id, "done_at", undo.previousDoneAt?.toString(), now)))
            }
            "delete" -> {
                val column = card.columnId?.let { activeColumn(it) } ?: return "unavailable"
                if (card.deletedAt == null || card.deletedAt != undo.expectedDeletedAt || card.columnId != undo.expectedColumnId || card.sortKey != undo.expectedSortKey || card.isDone != undo.expectedDone || card.doneAt != undo.expectedDoneAt) return "conflict"
                if (cardsAtKey(column.id, card.sortKey, card.id) != 0) return "conflict"
                check(restoreDeletedCard(card.id, now) == 1)
                insertOperations(listOf(cardOperation(card.id, "deleted_at", null, now)))
            }
            "create", "voice_create" -> {
                if (card.deletedAt != null || card.archivedWeekStart != null || card.columnId != undo.expectedColumnId || card.sortKey != undo.expectedSortKey ||
                    card.isDone != undo.expectedDone || card.doneAt != undo.expectedDoneAt || relatedRecordCount(card.id) != 0) return "conflict"
                check(markCardDeleted(card.id, now) == 1)
                insertOperations(listOf(cardOperation(card.id, null, null, now, OperationAction.DELETE)))
            }
            else -> return "unavailable"
        }
        check(consumeUndo(id, now) == 1)
        return "applied"
    }

    @Query("UPDATE cards SET title = :title, updated_at = :updatedAt WHERE id = :cardId")
    protected abstract suspend fun updateCardTitle(cardId: String, title: String, updatedAt: Long)

    @Query("UPDATE cards SET description = :description, updated_at = :updatedAt WHERE id = :cardId")
    protected abstract suspend fun updateCardDescription(cardId: String, description: String, updatedAt: Long)

    @Transaction
    open suspend fun setCardTitle(cardId: String, title: String, updatedAt: Long, operation: OperationEntity): Boolean {
        val card = activeBoardCard(cardId) ?: return false
        if (title.isBlank()) return false
        if (card.title == title) return true
        invalidateUndo(cardId, "voice_create", updatedAt)
        updateCardTitle(cardId, title, updatedAt)
        indexCards(listOf(card.copy(title = title)))
        insertOperations(listOf(operation))
        return true
    }

    @Transaction
    open suspend fun setCardDescription(cardId: String, description: String, updatedAt: Long, operation: OperationEntity, allowInbox: Boolean = false): Boolean {
        val card = (activeBoardCard(cardId) ?: if (allowInbox) activeInboxCard(cardId) else null) ?: return false
        if (card.description == description) return true
        invalidateUndo(cardId, "voice_create", updatedAt)
        updateCardDescription(cardId, description, updatedAt)
        indexCards(listOf(card.copy(description = description)))
        insertOperations(listOf(operation))
        return true
    }

    @Query("UPDATE cards SET deadline = :deadline, deadline_time = :deadlineTime, updated_at = :updatedAt WHERE id = :cardId")
    protected abstract suspend fun updateCardDeadline(cardId: String, deadline: String?, deadlineTime: String?, updatedAt: Long)

    @Transaction
    open suspend fun setCardDeadline(cardId: String, deadline: String?, updatedAt: Long, operation: OperationEntity): Boolean {
        val card = activeBoardCard(cardId) ?: return false
        writeCardDeadline(card, deadline, if (deadline == null) null else card.deadlineTime, updatedAt, operation)
        return true
    }

    @Transaction
    open suspend fun setCardDeadlineWithTime(cardId: String, deadline: String?, deadlineTime: String?, now: Long): Boolean {
        val card = activeBoardCard(cardId) ?: return false
        writeCardDeadline(card, deadline, deadlineTime, now, cardOperation(cardId, "deadline", deadline, now))
        return true
    }

    private suspend fun writeCardDeadline(card: CardEntity, deadline: String?, deadlineTime: String?, now: Long, operation: OperationEntity) {
        require(deadline != null || deadlineTime == null)
        if (card.deadline == deadline && card.deadlineTime == deadlineTime) return
        invalidateUndo(card.id, "voice_create", now)
        updateCardDeadline(card.id, deadline, deadlineTime, now)
        val changes = mutableListOf<OperationEntity>()
        if (card.deadline != deadline) changes.add(operation)
        if (card.deadlineTime != deadlineTime) changes.add(cardOperation(card.id, "deadline_time", deadlineTime, now))
        insertOperations(changes)
    }


    @Query("SELECT cards.* FROM cards LEFT JOIN board_columns ON board_columns.id = cards.column_id LEFT JOIN projects ON projects.id = board_columns.project_id WHERE cards.id = :cardId AND (cards.column_id IS NULL OR (board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL))")
    protected abstract suspend fun availableCardIncludingDeleted(cardId: String): CardEntity?

    @Query("UPDATE cards SET deleted_at = :now, updated_at = :now WHERE id = :cardId AND deleted_at IS NULL")
    protected abstract suspend fun markCardDeleted(cardId: String, now: Long): Int

    @Transaction
    open suspend fun deleteCard(cardId: String, now: Long, operation: OperationEntity): Boolean {
        val card = availableCardIncludingDeleted(cardId) ?: return false
        if (card.deletedAt != null) return true
        invalidateAllUndo(cardId, now)
        check(markCardDeleted(cardId, now) == 1)
        insertOperations(listOf(operation))
        insertUndo(undoSnapshot("delete", card, card.copy(deletedAt = now), now))
        return true
    }

    @Query("UPDATE cards SET is_done = :isDone, done_at = :doneAt, updated_at = :updatedAt WHERE id = :cardId")
    protected abstract suspend fun updateCardDone(cardId: String, isDone: Boolean, doneAt: Long?, updatedAt: Long)

    @Query("SELECT board_columns.* FROM board_columns JOIN projects ON projects.id = board_columns.project_id WHERE board_columns.id = :columnId AND board_columns.kind = 'custom' AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL AND projects.archived_at IS NULL")
    protected abstract suspend fun activeCustomColumn(columnId: String): ColumnEntity?

    @Query("SELECT * FROM board_columns WHERE project_id = :projectId AND deleted_at IS NULL ORDER BY sort_key, id")
    abstract suspend fun orderedColumns(projectId: String): List<ColumnEntity>

    @Query("UPDATE board_columns SET sort_key = :sortKey, updated_at = :now WHERE id = :columnId AND kind = 'custom' AND deleted_at IS NULL")
    protected abstract suspend fun updateCustomColumnOrder(columnId: String, sortKey: String, now: Long): Int

    @Transaction
    open suspend fun moveCustomColumn(columnId: String, beforeColumnId: String?, now: Long,
        between: (String?, String?) -> String, operation: (String) -> OperationEntity): Boolean {
        val source = activeCustomColumn(columnId) ?: return false
        val original = orderedColumns(source.projectId)
        if (beforeColumnId == columnId) return true
        val without = original.filterNot { it.id == columnId }
        val index = if (beforeColumnId == null) without.size else without.indexOfFirst { it.id == beforeColumnId }
        if (index < 0) return false
        val reordered = without.toMutableList().apply { add(index, source) }
        if (reordered.map { it.id } == original.map { it.id }) return true
        val before = without.getOrNull(index - 1)?.sortKey
        val after = without.getOrNull(index)?.sortKey
        if (before != null && after != null && before >= after) return false
        val key = between(before, after)
        check(updateCustomColumnOrder(columnId, key, now) == 1)
        insertOperations(listOf(operation(key)))
        return true
    }

    @Query("SELECT * FROM board_columns WHERE project_id = :projectId AND kind = 'later' AND deleted_at IS NULL")
    protected abstract suspend fun laterColumns(projectId: String): List<ColumnEntity>

    @Query("SELECT * FROM cards WHERE column_id = :columnId AND deleted_at IS NULL ORDER BY sort_key, id")
    protected abstract suspend fun allLiveCards(columnId: String): List<CardEntity>

    @Query("SELECT cards.* FROM cards JOIN board_columns ON board_columns.id = cards.column_id JOIN projects ON projects.id = board_columns.project_id WHERE cards.id = :cardId AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL AND projects.archived_at IS NULL")
    protected abstract suspend fun activeBoardCard(cardId: String): CardEntity?

    @Query("SELECT board_columns.* FROM board_columns JOIN projects ON projects.id = board_columns.project_id WHERE board_columns.id = :columnId AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL AND projects.archived_at IS NULL")
    abstract suspend fun activeColumn(columnId: String): ColumnEntity?

    @Query("SELECT ($NEXT_COLUMN_ID) FROM board_columns WHERE id = :sourceId")
    protected abstract suspend fun nextColumnId(sourceId: String): String?

    /** Проверка позиции, изменение полей карточки и журнал — под одной транзакцией. */
    @Transaction
    open suspend fun moveCard(
        cardId: String, targetColumnId: String, beforeCardId: String?, now: Long,
        between: (String?, String?) -> String,
        requireNextColumn: Boolean = false,
        operations: (CardEntity, String, String) -> List<OperationEntity>,
    ): BoardCardWrite? {
        val card = activeBoardCard(cardId) ?: return null
        val source = card.columnId?.let { activeColumn(it) } ?: return null
        val target = activeColumn(targetColumnId) ?: return null
        if (source.projectId != target.projectId) return null
        if (requireNextColumn && nextColumnId(source.id) != target.id) return null
        if (beforeCardId == cardId) return if (source.id == target.id) BoardCardWrite() else null
        val targetCards = allLiveCards(target.id)
        val visible = targetCards.filter { it.archivedWeekStart == null }
        if (beforeCardId != null && visible.none { it.id == beforeCardId }) return null
        if (source.id == target.id) {
            val previous = visible.map { it.id }
            val reordered = previous.filterNot { it == cardId }.toMutableList()
            val position = if (beforeCardId == null) reordered.size else reordered.indexOf(beforeCardId)
            if (position < 0) return null
            reordered.add(position, cardId)
            if (reordered == previous) return BoardCardWrite()
        }
        // Архивные карточки остаются на своих ключах и учитываются при выборе промежутка.
        val without = targetCards.filterNot { it.id == cardId }
        val position = if (beforeCardId == null) without.size else without.indexOfFirst { it.id == beforeCardId }
        if (position < 0) return null
        val left = without.getOrNull(position - 1)?.sortKey
        val right = without.getOrNull(position)?.sortKey
        if (left != null && right != null && left >= right) return null
        val key = between(left, right)
        invalidateUndo(cardId, "move", now)
        updateCardPosition(cardId, target.id, key, now)
        insertOperations(operations(card, target.id, key))
        val undoId = insertUndo(undoSnapshot("move", card, card.copy(columnId = target.id, sortKey = key), now))
        return BoardCardWrite(undoId)
    }

    @Query("UPDATE cards SET column_id = :targetId, sort_key = :sortKey, updated_at = :now WHERE id = :cardId AND deleted_at IS NULL")
    protected abstract suspend fun updateCardPosition(cardId: String, targetId: String?, sortKey: String, now: Long)

    @Query("UPDATE board_columns SET deleted_at = :now, updated_at = :now WHERE id = :columnId AND kind = 'custom' AND deleted_at IS NULL")
    protected abstract suspend fun markCustomColumnDeleted(columnId: String, now: Long): Int

    /** Проверка назначения, перенос всех живых карточек и журнал выполняются под одной транзакцией. */
    @Transaction
    open suspend fun deleteCustomColumn(
        columnId: String,
        now: Long,
        nextKey: (String?) -> String,
        moveOperations: (CardEntity, String, String) -> List<OperationEntity>,
        deleteOperation: OperationEntity,
        syncPacket: ((String, List<ColumnDeletionMove>) -> SyncQueueEntity)? = null,
    ): Boolean {
        val source = activeCustomColumn(columnId) ?: return false
        val destination = laterColumns(source.projectId).singleOrNull() ?: return false
        val cards = allLiveCards(columnId)
        val historyStart = if (syncPacket != null) historyBoundary() else null
        val moves = mutableListOf<ColumnDeletionMove>()
        var lastKey = lastCardSortKey(destination.id)
        for (card in cards) {
            val key = nextKey(lastKey)
            invalidateUndo(card.id, "move", now)
            updateCardPosition(card.id, destination.id, key, now)
            insertOperations(moveOperations(card, destination.id, key))
            moves.add(ColumnDeletionMove(card.id, key))
            lastKey = key
        }
        check(markCustomColumnDeleted(columnId, now) == 1)
        insertOperations(listOf(deleteOperation))
        // If packet construction or insertion fails Room rolls back the complete deletion.
        if (syncPacket != null) {
            val packet = syncPacket(destination.id, moves)
            insertColumnDeletePacket(packet)
            rememberPacketHistory(packet.operationId, actionHistory(checkNotNull(historyStart)))
        }
        return true
    }

    @Query("UPDATE board_columns SET title = :title, updated_at = :updatedAt WHERE id = :columnId AND deleted_at IS NULL AND title != :title AND EXISTS (SELECT 1 FROM projects WHERE projects.id = board_columns.project_id AND projects.deleted_at IS NULL AND projects.archived_at IS NULL)")
    protected abstract suspend fun updateColumnTitle(columnId: String, title: String, updatedAt: Long): Int

    @Transaction
    open suspend fun renameColumn(columnId: String, title: String, updatedAt: Long, operation: OperationEntity): Boolean {
        if (updateColumnTitle(columnId, title, updatedAt) == 0) return false
        insertOperations(listOf(operation))
        return true
    }

    @Query("UPDATE projects SET color = :color, updated_at = :updatedAt WHERE id = :projectId AND deleted_at IS NULL AND color != :color")
    protected abstract suspend fun updateProjectColor(projectId: String, color: String, updatedAt: Long): Int

    @Query("UPDATE projects SET is_pinned = :isPinned, updated_at = :updatedAt WHERE id = :projectId AND deleted_at IS NULL AND is_pinned != :isPinned")
    protected abstract suspend fun updateProjectPinned(projectId: String, isPinned: Boolean, updatedAt: Long): Int

    @Query("UPDATE projects SET archived_at = :archivedAt, updated_at = :updatedAt WHERE id = :projectId AND deleted_at IS NULL AND ((archived_at IS NULL AND :archivedAt IS NOT NULL) OR (archived_at IS NOT NULL AND :archivedAt IS NULL))")
    protected abstract suspend fun updateProjectArchive(projectId: String, archivedAt: Long?, updatedAt: Long): Int

    @Query("UPDATE projects SET deleted_at = :now, updated_at = :now WHERE id = :projectId AND archived_at IS NOT NULL AND deleted_at IS NULL")
    protected abstract suspend fun markArchivedProjectDeleted(projectId: String, now: Long): Int

    @Query("UPDATE cards SET deleted_at = :now, updated_at = :now WHERE deleted_at IS NULL AND column_id IN (SELECT id FROM board_columns WHERE project_id = :projectId)")
    protected abstract suspend fun markProjectCardsDeleted(projectId: String, now: Long)

    @Query("UPDATE board_columns SET deleted_at = :now, updated_at = :now WHERE project_id = :projectId AND deleted_at IS NULL")
    protected abstract suspend fun markProjectColumnsDeleted(projectId: String, now: Long)

    @Transaction
    open suspend fun deleteArchivedProject(projectId: String, now: Long, operation: OperationEntity): Boolean {
        if (markArchivedProjectDeleted(projectId, now) == 0) return false
        markProjectCardsDeleted(projectId, now)
        markProjectColumnsDeleted(projectId, now)
        insertOperations(listOf(operation))
        return true
    }

    @Transaction
    open suspend fun setProjectArchive(projectId: String, archivedAt: Long?, updatedAt: Long, operation: OperationEntity) {
        if (updateProjectArchive(projectId, archivedAt, updatedAt) != 0) insertOperations(listOf(operation))
    }

    @Transaction
    open suspend fun setProjectColor(projectId: String, color: String, updatedAt: Long, operation: OperationEntity) {
        if (updateProjectColor(projectId, color, updatedAt) != 0) insertOperations(listOf(operation))
    }

    @Transaction
    open suspend fun setProjectPinned(projectId: String, isPinned: Boolean, updatedAt: Long, operation: OperationEntity) {
        if (updateProjectPinned(projectId, isPinned, updatedAt) != 0) insertOperations(listOf(operation))
    }

    @Insert
    protected abstract suspend fun insertProjects(projects: List<ProjectEntity>)

    @Insert
    protected abstract suspend fun insertColumns(columns: List<ColumnEntity>)

    @Insert
    protected abstract suspend fun insertCards(cards: List<CardEntity>)

    @Query("SELECT * FROM checklist_items WHERE card_id = :cardId AND deleted_at IS NULL ORDER BY sort_key, id")
    protected abstract suspend fun liveChecklistItems(cardId: String): List<ChecklistItemEntity>

    @Insert
    protected abstract suspend fun insertChecklistItems(items: List<ChecklistItemEntity>)

    @Query("SELECT * FROM cards WHERE recurrence_id IS NOT NULL AND recurrence_week_start IS NULL AND deleted_at IS NULL AND archived_week_start IS NULL")
    protected abstract suspend fun recurringTemplates(): List<CardEntity>

    @Query("SELECT COUNT(*) FROM cards WHERE recurrence_id = :recurrenceId AND recurrence_week_start = :weekStart")
    protected abstract suspend fun recurringInstanceCount(recurrenceId: String, weekStart: String): Int

    @Query("SELECT * FROM cards WHERE column_id = :columnId AND deleted_at IS NULL AND archived_week_start IS NULL ORDER BY sort_key DESC, id DESC LIMIT 1")
    protected abstract suspend fun lastActiveCard(columnId: String): CardEntity?

    @Query("UPDATE cards SET recurrence_id = :recurrenceId, recurrence_week_start = NULL, updated_at = :now WHERE id = :cardId AND deleted_at IS NULL")
    protected abstract suspend fun updateCardRecurrence(cardId: String, recurrenceId: String?, now: Long): Int

    @Transaction
    open suspend fun setCardWeeklyRecurrence(cardId: String, enabled: Boolean, now: Long): Boolean {
        val recurrenceId = if (enabled) cardId else null
        if (updateCardRecurrence(cardId, recurrenceId, now) == 0) return false
        insertOperations(listOf(cardOperation(cardId, "recurrence_id", recurrenceId, now)))
        return true
    }

    @Transaction
    open suspend fun materializeRecurringCards(
        weekStart: String, now: Long, syncPacket: ((CardEntity, List<ChecklistItemEntity>) -> SyncQueueEntity)? = null,
    ): Int {
        val created = recurringTemplates().flatMap { template ->
            if (recurringInstanceCount(template.recurrenceId!!, weekStart) != 0) return@flatMap emptyList()
            val id = Uuid.random().toString()
            val key = lastActiveCard(template.columnId!!)?.sortKey?.let { "$it~$id" } ?: id
            listOf(template.copy(
                id = id,
                sortKey = key,
                isDone = false,
                doneAt = null,
                carryCount = 0,
                archivedWeekStart = null,
                archivedSortKey = null,
                createdAt = now,
                updatedAt = now,
                recurrenceWeekStart = weekStart,
            ))
        }
        if (created.isNotEmpty()) {
            insertCards(created)
            insertOperations(created.map { cardOperation(it.id, "recurrence_week_start", weekStart, now, OperationAction.CREATE) })
            val copiedItems = created.flatMap { instance ->
                val template = recurringTemplates().first { it.recurrenceId == instance.recurrenceId }
                liveChecklistItems(template.id).map { item ->
                    item.copy(
                        id = Uuid.random().toString(),
                        cardId = instance.id,
                        isDone = false,
                        createdAt = now,
                        updatedAt = now,
                    )
                }
            }
            if (copiedItems.isNotEmpty()) {
                insertChecklistItems(copiedItems)
                insertOperations(copiedItems.flatMap { item ->
                    listOf(
                        OperationEntity(Uuid.random().toString(), EntityType.CHECKLIST_ITEM, item.id, OperationAction.CREATE, null, item.title, now, null),
                        OperationEntity(Uuid.random().toString(), EntityType.CHECKLIST_ITEM, item.id, OperationAction.SET, "card_id", item.cardId, now, null),
                        OperationEntity(Uuid.random().toString(), EntityType.CHECKLIST_ITEM, item.id, OperationAction.SET, "sort_key", item.sortKey, now, null),
                        OperationEntity(Uuid.random().toString(), EntityType.CHECKLIST_ITEM, item.id, OperationAction.SET, "is_done", "false", now, null),
                    )
                })
            }
            if (syncPacket != null) {
                val itemsByCard = copiedItems.groupBy { it.cardId }
                for (card in created) {
                    val packet = syncPacket(card, itemsByCard[card.id].orEmpty())
                    require(packet.sequence == 0L && packet.state == "pending" && packet.failureCode == null)
                    require(packet.operationId.isNotBlank() && packet.accountId.isNotBlank() && packet.workspaceId.isNotBlank())
                    require(packet.protocolVersion > 0 && packet.payload.isNotBlank())
                    insertRecurringSyncPacket(packet)
                }
            }
        }
        return created.size
    }

    @Insert
    protected abstract suspend fun insertOperations(operations: List<OperationEntity>)

    @Insert
    protected abstract suspend fun insertMeta(meta: MetaEntity)

    /** Новый проект с его колонками и операциями — одной транзакцией. */
    @Transaction
    open suspend fun createProject(project: ProjectEntity, columns: List<ColumnEntity>, operations: List<OperationEntity>) {
        insertProjects(listOf(project))
        indexProjects(listOf(project))
        insertColumns(columns)
        insertOperations(operations)
    }

    @Transaction
    open suspend fun addColumn(column: ColumnEntity, operation: OperationEntity) {
        insertColumns(listOf(column))
        insertOperations(listOf(operation))
    }

    @Transaction
    open suspend fun addCard(card: CardEntity, operation: OperationEntity) {
        insertCards(listOf(card))
        indexCards(listOf(card))
        insertOperations(listOf(operation))
    }

    /** Вход для будущего голосового добавления: карточка и обратимая команда атомарны. */
    @Transaction
    open suspend fun addVoiceCard(id: String, columnId: String, title: String, now: Long, nextKey: (String?) -> String): Boolean {
        if (title.isBlank() || activeColumn(columnId) == null) return false
        val card = CardEntity(
            id = id,
            columnId = columnId,
            title = title,
            description = "",
            sortKey = nextKey(lastCardSortKey(columnId)),
            isDone = false,
            doneAt = null,
            deadline = null,
            carryCount = 0,
            archivedWeekStart = null,
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
            source = CardSourceValue.VOICE,
        )
        insertCards(listOf(card))
        indexCards(listOf(card))
        insertOperations(listOf(
            cardOperation(id, null, title, now, OperationAction.CREATE),
            cardOperation(id, "column_id", columnId, now),
            cardOperation(id, "sort_key", card.sortKey, now),
            cardOperation(id, "source", CardSourceValue.VOICE, now),
        ))
        insertUndo(undoSnapshot("voice_create", card, card, now))
        return true
    }

    /** Карточка команды и её отмена создаются одной транзакцией; колонка может отсутствовать для «Входящих». */
    @Transaction
    open suspend fun addCommandCard(
        id: String,
        columnId: String?,
        title: String,
        deadline: String?,
        source: String,
        now: Long,
        nextKey: (String?) -> String,
        deadlineTime: String? = null,
    ): Long? {
        if (title.isBlank() || columnId != null && activeColumn(columnId) == null) return null
        val key = nextKey(if (columnId == null) lastInboxSortKey() else lastCardSortKey(columnId))
        val card = CardEntity(id, columnId, title, "", key, false, null, deadline, 0, null, now, now, null, source = source, deadlineTime = deadlineTime)
        insertCards(listOf(card))
        indexCards(listOf(card))
        val operations = buildList {
            add(cardOperation(id, null, title, now, OperationAction.CREATE))
            if (columnId != null) add(cardOperation(id, "column_id", columnId, now))
            add(cardOperation(id, "sort_key", key, now))
            add(cardOperation(id, "source", source, now))
            if (deadline != null) add(cardOperation(id, "deadline", deadline, now))
            if (deadlineTime != null) add(cardOperation(id, "deadline_time", deadlineTime, now))
        }
        insertOperations(operations)
        return insertUndo(undoSnapshot("create", card, card, now))
    }

    @Transaction
    open suspend fun setCardDone(cardId: String, isDone: Boolean, doneAt: Long?, updatedAt: Long, operation: OperationEntity): BoardCardWrite? {
        val card = activeBoardCard(cardId) ?: activeInboxCard(cardId) ?: return null
        if (card.isDone == isDone) return BoardCardWrite()
        invalidateUndo(cardId, "status", updatedAt)
        updateCardDone(cardId, isDone, doneAt, updatedAt)
        insertOperations(listOf(operation))
        // Отмена через уведомление пока есть только у карточек доски.
        val undoId = if (card.columnId != null) {
            insertUndo(undoSnapshot("status", card, card.copy(isDone = isDone, doneAt = doneAt), updatedAt))
        } else null
        return BoardCardWrite(undoId)
    }

    @Query("SELECT * FROM cards WHERE id = :cardId AND column_id IS NULL AND deleted_at IS NULL AND archived_week_start IS NULL")
    protected abstract suspend fun activeInboxCard(cardId: String): CardEntity?

    // Карточки, добавленные после переноса, не занимают исходную позицию операции с доступной отменой.
    @Query(
        "SELECT MAX(sort_key) FROM (SELECT sort_key FROM cards WHERE column_id IS NULL UNION ALL " +
            "SELECT previous_sort_key AS sort_key FROM undo_actions WHERE kind = 'move' AND previous_column_id IS NULL " +
            "AND consumed_at IS NULL AND invalidated_at IS NULL)",
    )
    protected abstract suspend fun lastInboxSortKey(): String?

    @Transaction
    open suspend fun setInboxCardDeadline(cardId: String, deadline: String?, now: Long): Boolean {
        val card = activeInboxCard(cardId) ?: return false
        writeCardDeadline(card, deadline, if (deadline == null) null else card.deadlineTime, now, cardOperation(cardId, "deadline", deadline, now))
        return true
    }

    @Transaction
    open suspend fun setInboxCardDeadlineWithTime(cardId: String, deadline: String?, deadlineTime: String?, now: Long): Boolean {
        val card = activeInboxCard(cardId) ?: return false
        writeCardDeadline(card, deadline, deadlineTime, now, cardOperation(cardId, "deadline", deadline, now))
        return true
    }

    /** Перенос, явная правка дедлайна, журнал и запись отмены фиксируются вместе. */
    @Transaction
    open suspend fun moveInboxCard(
        cardId: String,
        projectId: String,
        columnId: String,
        updateDeadline: Boolean,
        deadline: String?,
        now: Long,
        nextKey: (String?) -> String,
        deadlineTime: String? = null,
    ): Long? {
        val card = activeInboxCard(cardId) ?: return null
        val target = activeColumn(columnId)?.takeIf { it.projectId == projectId } ?: return null
        val key = nextKey(lastCardSortKey(target.id))
        invalidateUndo(card.id, "move", now)
        updateCardPosition(card.id, target.id, key, now)
        insertOperations(listOf(
            cardOperation(card.id, "column_id", target.id, now),
            cardOperation(card.id, "sort_key", key, now),
        ))
        if (updateDeadline) writeCardDeadline(card, deadline, deadlineTime, now, cardOperation(card.id, "deadline", deadline, now))
        return insertUndo(undoSnapshot("move", card, card.copy(columnId = target.id, sortKey = key), now))
    }


    /** Карточка во «Входящих» (I01): новый ключ в конце, источник и операции журнала — одной транзакцией. */
    @Transaction
    open suspend fun addInboxCard(id: String, title: String, source: String, now: Long, nextKey: (String?) -> String): CardEntity? {
        if (title.isBlank()) return null
        val card = CardEntity(id, null, title, "", nextKey(lastInboxSortKey()), false, null, null, 0, null, now, now, null, source = source)
        insertCards(listOf(card))
        indexCards(listOf(card))
        insertOperations(listOf(
            cardOperation(id, null, title, now, OperationAction.CREATE),
            cardOperation(id, "sort_key", card.sortKey, now),
            cardOperation(id, "source", source, now),
        ))
        return card
    }

    /** Открытые и выполненные карточки «Входящих» вне архива. */
    @Query("SELECT * FROM cards WHERE column_id IS NULL AND deleted_at IS NULL AND archived_week_start IS NULL ORDER BY sort_key, id")
    abstract fun observeInbox(): Flow<List<CardEntity>>

    /** Архив входящих: новые недели сверху, внутри недели — порядок во «Входящих». */
    @Query("SELECT * FROM cards WHERE column_id IS NULL AND deleted_at IS NULL AND archived_week_start IS NOT NULL ORDER BY archived_week_start DESC, archived_sort_key, id")
    abstract fun observeInboxArchive(): Flow<List<CardEntity>>

    /** Перенос готового снимка данных вместе с отметкой о переносе — одной транзакцией. */
    @Transaction
    open suspend fun importSnapshot(
        projects: List<ProjectEntity>,
        columns: List<ColumnEntity>,
        cards: List<CardEntity>,
        marker: MetaEntity,
    ) {
        insertProjects(projects)
        insertColumns(columns)
        insertCards(cards)
        indexProjects(projects)
        indexCards(cards)
        insertMeta(marker)
    }

    @Insert
    abstract suspend fun putMeta(meta: MetaEntity)

    // Поиск (S02). Индекс хранит основы для всех записей, включая удалённые: восстановление не требует переиндексации,
    // а удалённое и архивное отсекается по исходным таблицам.

    @Insert protected abstract suspend fun insertSearchRows(rows: List<SearchIndexEntity>)

    @Query("DELETE FROM search_index WHERE kind = :kind AND entity_id IN (:ids)")
    protected abstract suspend fun deleteSearchRows(kind: String, ids: List<String>)

    @Query("DELETE FROM search_index")
    protected abstract suspend fun clearSearchIndex()

    @Query("SELECT * FROM projects")
    protected abstract suspend fun allProjectsForIndex(): List<ProjectEntity>

    @Query("SELECT * FROM cards")
    protected abstract suspend fun allCardsForIndex(): List<CardEntity>

    @Query("SELECT * FROM projects WHERE id IN (:ids)")
    protected abstract suspend fun projectsForIndex(ids: List<String>): List<ProjectEntity>

    @Query("SELECT * FROM cards WHERE id IN (:ids)")
    protected abstract suspend fun cardsForIndex(ids: List<String>): List<CardEntity>

    /** Part of the download transaction, including removal of displaced rows. */
    @Transaction
    open suspend fun refreshDownloadedSearchRows(projects: Set<String>, cards: Set<String>) {
        projects.chunked(500).forEach { ids ->
            indexProjects(projectsForIndex(ids), ids)
        }
        cards.chunked(500).forEach { ids ->
            indexCards(cardsForIndex(ids), ids)
        }
    }

    private suspend fun indexProjects(projects: List<ProjectEntity>, affectedIds: List<String> = projects.map { it.id }) =
        replaceSearchRows(
            kind = SearchKindValue.PROJECT,
            rows = projects.map { SearchIndexEntity(it.id, SearchKindValue.PROJECT, SearchText.terms(it.name), "") },
            affectedIds = affectedIds,
        )

    private suspend fun indexCards(cards: List<CardEntity>, affectedIds: List<String> = cards.map { it.id }) =
        replaceSearchRows(
            kind = SearchKindValue.CARD,
            rows = cards.map { SearchIndexEntity(it.id, SearchKindValue.CARD, SearchText.terms(it.title), SearchText.terms(it.description)) },
            affectedIds = affectedIds,
        )

    private suspend fun replaceSearchRows(kind: String, rows: List<SearchIndexEntity>, affectedIds: List<String>) {
        affectedIds.chunked(500).forEach { deleteSearchRows(kind, it) }
        if (rows.isNotEmpty()) insertSearchRows(rows)
    }

    /** Полная перестройка индекса, если версия нормализации в `meta` отличается. Возвращает `true`, если индекс перестроен. */
    @Transaction
    open suspend fun rebuildSearchIndexIfNeeded(): Boolean {
        if (meta(SEARCH_INDEX_VERSION_KEY) == SearchText.VERSION) return false
        clearSearchIndex()
        indexProjects(allProjectsForIndex())
        indexCards(allCardsForIndex())
        upsertMeta(SEARCH_INDEX_VERSION_KEY, SearchText.VERSION)
        return true
    }

    @Query("""
        SELECT projects.*, search_index.title_terms AS title_terms FROM search_index
        JOIN projects ON projects.id = search_index.entity_id
        WHERE search_index MATCH :match AND search_index.kind = 'project' AND projects.deleted_at IS NULL
    """)
    abstract suspend fun searchProjects(match: String): List<SearchProjectRow>

    @Query("""
        SELECT cards.*, search_index.title_terms AS title_terms, projects.id AS project_id, projects.name AS project_name,
            projects.archived_at AS project_archived_at, projects.color AS project_color, board_columns.title AS column_title,
            next_column.id AS next_column_id, next_column.title AS next_column_title,
            (SELECT COUNT(*) FROM checklist_items WHERE checklist_items.card_id = cards.id AND checklist_items.deleted_at IS NULL) AS checklist_total,
            (SELECT COUNT(*) FROM checklist_items WHERE checklist_items.card_id = cards.id AND checklist_items.deleted_at IS NULL AND checklist_items.is_done = 1) AS checklist_done
        FROM search_index
        JOIN cards ON cards.id = search_index.entity_id
        LEFT JOIN board_columns ON board_columns.id = cards.column_id
        LEFT JOIN projects ON projects.id = board_columns.project_id
        LEFT JOIN board_columns AS next_column ON next_column.id = ($NEXT_COLUMN_ID)
            AND cards.archived_week_start IS NULL AND projects.archived_at IS NULL
        WHERE search_index MATCH :match AND search_index.kind = 'card' AND cards.deleted_at IS NULL
            AND (cards.column_id IS NULL OR (board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL))
    """)
    abstract suspend fun searchCards(match: String): List<SearchCardRow>

    @Query("""
        SELECT DISTINCT closed_weeks.* FROM closed_weeks
        JOIN cards ON cards.archived_week_start = closed_weeks.week_start
        JOIN board_columns ON board_columns.id = cards.column_id
        JOIN projects ON projects.id = board_columns.project_id
        WHERE projects.id = :projectId AND projects.deleted_at IS NULL AND cards.deleted_at IS NULL
        ORDER BY closed_weeks.week_start DESC
    """)
    abstract fun observeArchivedWeeks(projectId: String): Flow<List<ClosedWeekEntity>>

    @Query("""
        SELECT cards.* FROM cards
        JOIN board_columns ON board_columns.id = cards.column_id
        JOIN projects ON projects.id = board_columns.project_id
        WHERE projects.id = :projectId AND projects.deleted_at IS NULL
          AND cards.deleted_at IS NULL AND cards.archived_week_start = :weekStart
        ORDER BY cards.archived_sort_key, cards.id
    """)
    abstract fun observeArchivedWeekCards(projectId: String, weekStart: String): Flow<List<CardEntity>>

    @Query("SELECT closed_weeks.* FROM closed_weeks WHERE EXISTS (SELECT 1 FROM cards WHERE cards.column_id IS NULL AND cards.deleted_at IS NULL AND cards.archived_week_start = closed_weeks.week_start) ORDER BY week_start DESC")
    abstract fun observeInboxArchivedWeeks(): Flow<List<ClosedWeekEntity>>

    @Query("SELECT * FROM cards WHERE column_id IS NULL AND deleted_at IS NULL AND archived_week_start = :weekStart ORDER BY archived_sort_key, id")
    abstract fun observeInboxArchivedWeekCards(weekStart: String): Flow<List<CardEntity>>

    @Query("SELECT * FROM cards WHERE id = :cardId")
    abstract suspend fun cardById(cardId: String): CardEntity?

    @Query("SELECT projects.* FROM projects JOIN board_columns ON board_columns.project_id = projects.id WHERE board_columns.id = :columnId")
    protected abstract suspend fun projectOfColumn(columnId: String): ProjectEntity?

    @Query("SELECT * FROM board_columns WHERE project_id = :projectId AND kind = 'current_week' AND deleted_at IS NULL LIMIT 1")
    protected abstract suspend fun currentWeekColumn(projectId: String): ColumnEntity?

    @Query("UPDATE cards SET column_id = :columnId, sort_key = :sortKey, is_done = 0, done_at = NULL, archived_week_start = NULL, archived_sort_key = NULL, updated_at = :now WHERE id = :cardId AND archived_week_start IS NOT NULL AND deleted_at IS NULL")
    protected abstract suspend fun updateReturnedCard(cardId: String, columnId: String?, sortKey: String, now: Long): Int

    /**
     * Возвращает архивную карточку открытой в конец текущей недели её проекта (W11).
     * Результат: returned, already_returned, project_archived или unavailable. Повтор не пишет операций.
     */
    @Transaction
    open suspend fun returnArchivedCard(
        cardId: String,
        now: Long,
        keyAfter: (String?) -> String,
        syncPacket: ((CardEntity, String?, String) -> SyncQueueEntity)? = null,
    ): String {
        val card = cardById(cardId) ?: return "unavailable"
        if (card.deletedAt != null) return "unavailable"
        if (card.archivedWeekStart == null) return "already_returned"
        val targetId = if (card.columnId == null) null else {
            val project = projectOfColumn(card.columnId) ?: return "unavailable"
            if (project.deletedAt != null) return "unavailable"
            if (project.archivedAt != null) return "project_archived"
            (currentWeekColumn(project.id) ?: return "unavailable").id
        }
        val key = keyAfter(if (targetId == null) lastInboxSortKey() else lastCardSortKey(targetId))
        val historyStart = if (syncPacket != null) historyBoundary() else null
        check(updateReturnedCard(cardId, targetId, key, now) == 1)
        invalidateAllUndo(cardId, now)
        insertOperations(listOf(
            cardOperation(cardId, "archived_week_start", null, now),
            cardOperation(cardId, "archived_sort_key", null, now),
            cardOperation(cardId, "is_done", "false", now),
            cardOperation(cardId, "done_at", null, now),
            cardOperation(cardId, "column_id", targetId, now),
            cardOperation(cardId, "sort_key", key, now),
        ))
        if (syncPacket != null) {
            val packet = syncPacket(card, targetId, key)
            require(packet.sequence == 0L && packet.state == "pending" && packet.failureCode == null)
            require(packet.operationId.isNotBlank() && packet.accountId.isNotBlank() && packet.workspaceId.isNotBlank())
            require(packet.protocolVersion > 0 && packet.payload.isNotBlank())
            insertArchivedReturnSyncPacket(packet)
            rememberPacketHistory(packet.operationId, actionHistory(checkNotNull(historyStart)))
        }
        return "returned"
    }

    @Query("SELECT * FROM closed_week_projects WHERE project_id = :projectId")
    abstract fun observeClosedWeekProjects(projectId: String): Flow<List<ClosedWeekProjectEntity>>

    @Query("""
        SELECT p.id AS projectId, p.name AS projectName, p.color AS projectColor,
               totals.archived AS archived, totals.carried AS carried, totals.raised AS raised
        FROM closed_week_projects AS totals JOIN projects AS p ON p.id = totals.project_id
        WHERE totals.week_start = :weekStart ORDER BY p.sort_key, p.id
    """)
    abstract fun observeSummaryProjects(weekStart: String): Flow<List<WeekSummaryProjectRow>>

    @Query("SELECT * FROM week_summary_cards WHERE week_start = :weekStart ORDER BY position")
    abstract fun observeSummaryCarriedCards(weekStart: String): Flow<List<WeekSummaryCardEntity>>

    @Query("SELECT * FROM closed_weeks WHERE week_start = :weekStart")
    abstract suspend fun closedWeek(weekStart: String): ClosedWeekEntity?

    @Query("SELECT MAX(week_start) FROM closed_weeks")
    abstract suspend fun lastClosedWeek(): String?

    @Query("""
        SELECT MAX(boundary) FROM (
            SELECT date(MAX(week_start), '+7 days') AS boundary FROM closed_weeks
            UNION ALL SELECT value AS boundary FROM meta WHERE key = :trackingKey
        )
    """)
    abstract fun observeActiveWeekStart(trackingKey: String): Flow<String?>

    @Query("""
        SELECT * FROM closed_weeks
        WHERE week_start > (SELECT value FROM meta WHERE key = 'last_dismissed_week_summary')
        ORDER BY week_start LIMIT 1
    """)
    abstract fun observePendingWeekSummary(): Flow<ClosedWeekEntity?>

    @Query("""
        INSERT OR IGNORE INTO meta (key, value)
        SELECT 'last_dismissed_week_summary', COALESCE(MAX(week_start), '') FROM closed_weeks
    """)
    protected abstract suspend fun enableWeekSummaries()

    @Query("""
        UPDATE meta SET value = :weekStart WHERE key = 'last_dismissed_week_summary'
          AND :weekStart = (SELECT MIN(week_start) FROM closed_weeks WHERE week_start > meta.value)
    """)
    abstract suspend fun dismissWeekSummary(weekStart: String)

    @Query("DELETE FROM meta WHERE key = :key")
    protected abstract suspend fun deleteMeta(key: String)

    @Query("SELECT * FROM meta WHERE key IN (:keys)")
    abstract fun observeMetas(keys: List<String>): Flow<List<MetaEntity>>

    /** Сохраняет значения настроек одной транзакцией с операциями журнала; `null` удаляет ключ. */
    @Transaction
    open suspend fun saveMetas(values: Map<String, String?>, operations: List<OperationEntity>) {
        values.forEach { (key, value) -> if (value == null) deleteMeta(key) else upsertMeta(key, value) }
        insertOperations(operations)
    }

    /** Записывает значение, только если ключа ещё нет. */
    @Query("INSERT OR IGNORE INTO meta (key, value) VALUES (:key, :value)")
    abstract suspend fun insertMetaIfAbsent(key: String, value: String)

    @Query("SELECT * FROM closed_week_projects WHERE week_start = :weekStart ORDER BY project_id")
    abstract suspend fun closedWeekProjects(weekStart: String): List<ClosedWeekProjectEntity>

    @Query("SELECT * FROM projects WHERE deleted_at IS NULL ORDER BY is_pinned DESC, sort_key, id")
    protected abstract suspend fun closingProjects(): List<ProjectEntity>

    @Query("SELECT board_columns.* FROM board_columns JOIN projects ON projects.id = board_columns.project_id WHERE board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL ORDER BY board_columns.sort_key, board_columns.id")
    protected abstract suspend fun closingColumns(): List<ColumnEntity>

    @Query("SELECT cards.* FROM cards JOIN board_columns ON board_columns.id = cards.column_id JOIN projects ON projects.id = board_columns.project_id WHERE cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL ORDER BY cards.sort_key, cards.id")
    protected abstract suspend fun closingCards(): List<CardEntity>

    /** Наблюдаемые копии запросов закрытия для прогноза (U03): тот же отбор и порядок. */
    @Query("SELECT * FROM projects WHERE deleted_at IS NULL ORDER BY is_pinned DESC, sort_key, id")
    abstract fun observeClosingProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT board_columns.* FROM board_columns JOIN projects ON projects.id = board_columns.project_id WHERE board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL ORDER BY board_columns.sort_key, board_columns.id")
    abstract fun observeClosingColumns(): Flow<List<ColumnEntity>>

    @Query("SELECT cards.* FROM cards JOIN board_columns ON board_columns.id = cards.column_id JOIN projects ON projects.id = board_columns.project_id WHERE cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL ORDER BY cards.sort_key, cards.id")
    abstract fun observeClosingCards(): Flow<List<CardEntity>>

    @Query("SELECT column_id AS columnId, MAX(sort_key) AS sortKey FROM cards WHERE column_id IS NOT NULL GROUP BY column_id")
    protected abstract suspend fun lastSortKeys(): List<ColumnSortKey>

    /** Карточки «Входящих» без архива, включая удалённые, — как карточки колонок для закрытия. */
    @Query("SELECT * FROM cards WHERE column_id IS NULL AND archived_week_start IS NULL ORDER BY sort_key, id")
    protected abstract suspend fun closingInboxCards(): List<CardEntity>

    @Query("SELECT * FROM cards WHERE column_id IS NULL AND archived_week_start IS NULL ORDER BY sort_key, id")
    abstract fun observeClosingInboxCards(): Flow<List<CardEntity>>

    @Query("UPDATE cards SET column_id = :columnId, sort_key = :sortKey, carry_count = :carryCount, archived_week_start = :archivedWeekStart, archived_sort_key = :archivedSortKey, updated_at = :now WHERE id = :cardId AND deleted_at IS NULL AND archived_week_start IS NULL")
    protected abstract suspend fun applyClosing(cardId: String, columnId: String?, sortKey: String, carryCount: Int, archivedWeekStart: String?, archivedSortKey: String?, now: Long): Int

    @Query("DELETE FROM closed_week_projects WHERE week_start = :week")
    protected abstract suspend fun clearWeekProjects(week: String)

    @Query("DELETE FROM week_summary_cards WHERE week_start = :week")
    protected abstract suspend fun clearWeekCards(week: String)

    @Query("DELETE FROM operations WHERE id GLOB 'provisional:' || :week || ':*'")
    protected abstract suspend fun clearProvisionalHistory(week: String)

    @androidx.room3.Upsert
    protected abstract suspend fun putWeek(week: ClosedWeekEntity)

    // Сервер может закрыть первую отслеживаемую неделю раньше устройства.
    // Более ранние недели из снимка остаются в архиве независимо от порядка загрузки.
    @Query("""
        INSERT OR IGNORE INTO meta (key, value)
        SELECT 'last_dismissed_week_summary', date(value, '-1 day')
        FROM meta WHERE key = 'week_tracking_start'
    """)
    protected abstract suspend fun enableCloudWeekSummaries()

    @Transaction
    open suspend fun confirmWeek(
        week: ClosedWeekEntity, projects: List<ClosedWeekProjectEntity>, cards: List<WeekSummaryCardEntity>,
    ) {
        enableCloudWeekSummaries()
        clearWeekProjects(week.weekStart)
        clearWeekCards(week.weekStart)
        clearProvisionalHistory(week.weekStart)
        putWeek(week)
        insertClosedWeekProjects(projects)
        insertWeekSummaryCards(cards)
    }

    @Insert protected abstract suspend fun insertClosedWeek(week: ClosedWeekEntity)

    @Insert protected abstract suspend fun insertClosedWeekProjects(projects: List<ClosedWeekProjectEntity>)
    @Insert protected abstract suspend fun insertWeekSummaryCards(cards: List<WeekSummaryCardEntity>)

    /**
     * Проверка периода, чтение доски и запись результата — одной транзакцией: повторный или
     * параллельный вызов видит уже закрытую неделю, а сбой любой записи откатывает всё.
     * Возвращает `null`, если неделя уже закрыта.
     */
    @Transaction
    open suspend fun closeWeek(weekStart: String, now: Long, plan: (WeekClosingSnapshot) -> WeekClosingWrite): WeekClosingWrite? {
        if (closedWeek(weekStart) != null) return null
        val snapshot = WeekClosingSnapshot(closingProjects(), closingColumns(), closingCards(), lastSortKeys().associate { it.columnId to it.sortKey }, closingInboxCards())
        val write = plan(snapshot)
        for (card in write.cards) {
            invalidateAllUndo(card.cardId, now)
            check(applyClosing(card.cardId, card.columnId, card.sortKey, card.carryCount, card.archivedWeekStart, card.archivedSortKey, now) == 1)
        }
        insertOperations(write.operations)
        // У недель, закрытых до появления сводки, остаётся прежний статус.
        enableWeekSummaries()
        insertClosedWeek(write.week)
        if (write.projects.isNotEmpty()) insertClosedWeekProjects(write.projects)
        if (write.summaryCards.isNotEmpty()) insertWeekSummaryCards(write.summaryCards)
        return write
    }
}

class ColumnSortKey(val columnId: String, val sortKey: String)


data class WeekSummaryProjectRow(
    val projectId: String,
    val projectName: String,
    val projectColor: String,
    val archived: Int,
    val carried: Int,
    val raised: Int,
)

/** Строка «Моей недели»: карточка текущей недели вместе с проектом и счётчиками метаданных. */
data class MyWeekRow(
    val cardId: String,
    val title: String,
    val isDone: Boolean,
    val deadline: String?,
    val deadlineTime: String?,
    val carryCount: Int,
    val projectId: String,
    val projectName: String,
    val projectColor: String,
    val checklistTotal: Int,
    val checklistDone: Int,
    val commentCount: Int,
)

data class BoardCardWrite(val undoId: Long? = null)

const val SEARCH_INDEX_VERSION_KEY = "search_index_version"

data class SearchProjectRow(
    @androidx.room3.Embedded val project: ProjectEntity,
    @androidx.room3.ColumnInfo(name = "title_terms") val titleTerms: String,
)

data class SearchCardRow(
    @androidx.room3.Embedded val card: CardEntity,
    @androidx.room3.ColumnInfo(name = "title_terms") val titleTerms: String,
    @androidx.room3.ColumnInfo(name = "project_id") val projectId: String?,
    @androidx.room3.ColumnInfo(name = "project_name") val projectName: String?,
    @androidx.room3.ColumnInfo(name = "project_archived_at") val projectArchivedAt: Long?,
    @androidx.room3.ColumnInfo(name = "project_color") val projectColor: String?,
    @androidx.room3.ColumnInfo(name = "column_title") val columnTitle: String?,
    @androidx.room3.ColumnInfo(name = "next_column_id") val nextColumnId: String?,
    @androidx.room3.ColumnInfo(name = "next_column_title") val nextColumnTitle: String?,
    @androidx.room3.ColumnInfo(name = "checklist_total") val checklistTotal: Int,
    @androidx.room3.ColumnInfo(name = "checklist_done") val checklistDone: Int,
)
