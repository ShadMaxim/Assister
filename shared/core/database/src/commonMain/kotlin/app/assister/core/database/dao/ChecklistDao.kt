@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.assister.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import app.assister.core.database.entity.ChecklistItemEntity
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow

/** Пункты одной карточки имеют собственные ID, порядок и независимые операции. */
@Dao
abstract class ChecklistDao {
    @Query("SELECT * FROM checklist_items WHERE card_id = :cardId AND deleted_at IS NULL ORDER BY sort_key, id")
    abstract fun observeItems(cardId: String): Flow<List<ChecklistItemEntity>>

    @Query("SELECT checklist_items.* FROM checklist_items JOIN cards ON cards.id = checklist_items.card_id JOIN board_columns ON board_columns.id = cards.column_id WHERE board_columns.project_id = :projectId AND checklist_items.deleted_at IS NULL AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL ORDER BY checklist_items.sort_key, checklist_items.id")
    abstract fun observeProjectItems(projectId: String): Flow<List<ChecklistItemEntity>>

    @Transaction
    open suspend fun appendItem(id: String, cardId: String, title: String, now: Long, nextKey: (String?) -> String): Boolean {
        if (title.isBlank() || activeCardCount(cardId) == 0) return false
        return createItem(ChecklistItemEntity(id, cardId, title, nextKey(lastSortKey(cardId)), false, now, now, null))
    }

    @Query("SELECT * FROM checklist_items WHERE id = :id AND deleted_at IS NULL")
    protected abstract suspend fun liveItem(id: String): ChecklistItemEntity?

    @Query("SELECT COUNT(*) FROM cards JOIN board_columns ON board_columns.id = cards.column_id JOIN projects ON projects.id = board_columns.project_id WHERE cards.id = :cardId AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL AND projects.archived_at IS NULL")
    protected abstract suspend fun activeCardCount(cardId: String): Int

    @Query("SELECT sort_key FROM checklist_items WHERE card_id = :cardId AND deleted_at IS NULL ORDER BY sort_key DESC, id DESC LIMIT 1")
    abstract suspend fun lastSortKey(cardId: String): String?

    @Insert protected abstract suspend fun insertItem(item: ChecklistItemEntity)
    @Insert protected abstract suspend fun insertOperations(operations: List<OperationEntity>)

    @Query("UPDATE checklist_items SET title = :title, updated_at = :now WHERE id = :id")
    protected abstract suspend fun updateTitle(id: String, title: String, now: Long)
    @Query("UPDATE checklist_items SET is_done = :done, updated_at = :now WHERE id = :id")
    protected abstract suspend fun updateDone(id: String, done: Boolean, now: Long)
    @Query("UPDATE checklist_items SET sort_key = :key, updated_at = :now WHERE id = :id")
    protected abstract suspend fun updateSortKey(id: String, key: String, now: Long)
    @Query("UPDATE checklist_items SET deleted_at = :now, updated_at = :now WHERE id = :id")
    protected abstract suspend fun markDeleted(id: String, now: Long)

    private fun operation(id: String, action: String, field: String?, value: String?, now: Long) = OperationEntity(
        id = Uuid.random().toString(),
        entityType = EntityType.CHECKLIST_ITEM,
        entityId = id,
        action = action,
        field = field,
        value = value,
        createdAt = now,
        syncedAt = null,
    )

    /** Создание полностью описывает принадлежность, порядок и начальный статус в журнале. */
    @Transaction
    open suspend fun createItem(item: ChecklistItemEntity): Boolean {
        if (item.title.isBlank() || item.sortKey.isBlank() || item.deletedAt != null || activeCardCount(item.cardId) == 0) return false
        insertItem(item)
        insertOperations(listOf(
            operation(item.id, OperationAction.CREATE, null, item.title, item.createdAt),
            operation(item.id, OperationAction.SET, "card_id", item.cardId, item.createdAt),
            operation(item.id, OperationAction.SET, "sort_key", item.sortKey, item.createdAt),
            operation(item.id, OperationAction.SET, "is_done", item.isDone.toString(), item.createdAt),
        ))
        return true
    }

    @Transaction
    open suspend fun setTitle(id: String, title: String, now: Long): Boolean {
        val item = liveItem(id) ?: return false
        if (title.isBlank() || activeCardCount(item.cardId) == 0) return false
        if (item.title == title) return true
        updateTitle(id, title, now)
        insertOperations(listOf(operation(id, OperationAction.SET, "title", title, now)))
        return true
    }

    @Transaction
    open suspend fun setDone(id: String, done: Boolean, now: Long): Boolean {
        val item = liveItem(id) ?: return false
        if (activeCardCount(item.cardId) == 0) return false
        if (item.isDone == done) return true
        updateDone(id, done, now)
        insertOperations(listOf(operation(id, OperationAction.SET, "is_done", done.toString(), now)))
        return true
    }

    @Transaction
    open suspend fun setSortKey(id: String, key: String, now: Long): Boolean {
        val item = liveItem(id) ?: return false
        if (key.isBlank() || activeCardCount(item.cardId) == 0) return false
        if (item.sortKey == key) return true
        updateSortKey(id, key, now)
        insertOperations(listOf(operation(id, OperationAction.SET, "sort_key", key, now)))
        return true
    }

    @Transaction
    open suspend fun deleteItem(id: String, now: Long): Boolean {
        val item = liveItem(id) ?: return false
        if (activeCardCount(item.cardId) == 0) return false
        markDeleted(id, now)
        insertOperations(listOf(operation(id, OperationAction.DELETE, null, null, now)))
        return true
    }
}
