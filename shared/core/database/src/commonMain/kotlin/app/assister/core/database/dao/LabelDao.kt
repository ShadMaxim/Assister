@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.assister.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import app.assister.core.database.entity.CardLabelEntity
import app.assister.core.database.entity.LabelEntity
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow

@Dao
abstract class LabelDao {
    @Query("SELECT * FROM labels WHERE deleted_at IS NULL ORDER BY normalized_name, id")
    abstract fun observeLabels(): Flow<List<LabelEntity>>
    @Query("SELECT card_labels.* FROM card_labels JOIN cards ON cards.id = card_labels.card_id JOIN board_columns ON board_columns.id = cards.column_id WHERE board_columns.project_id = :projectId AND card_labels.deleted_at IS NULL AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL")
    abstract fun observeProjectLinks(projectId: String): Flow<List<CardLabelEntity>>
    @Query("SELECT * FROM labels WHERE normalized_name = :normalized AND deleted_at IS NULL LIMIT 1")
    protected abstract suspend fun labelByName(normalized: String): LabelEntity?
    @Query("SELECT * FROM labels WHERE id = :id AND deleted_at IS NULL")
    protected abstract suspend fun activeLabel(id: String): LabelEntity?
    @Query("SELECT * FROM card_labels WHERE card_id = :cardId AND label_id = :labelId LIMIT 1")
    protected abstract suspend fun link(cardId: String, labelId: String): CardLabelEntity?
    @Query("SELECT COUNT(*) FROM cards JOIN board_columns ON board_columns.id = cards.column_id JOIN projects ON projects.id = board_columns.project_id WHERE cards.id = :cardId AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL AND projects.archived_at IS NULL")
    protected abstract suspend fun activeCardCount(cardId: String): Int
    @Insert protected abstract suspend fun insertLabel(label: LabelEntity)
    @Insert protected abstract suspend fun insertLink(link: CardLabelEntity)
    @Insert protected abstract suspend fun insertOperations(ops: List<OperationEntity>)
    @Query("UPDATE card_labels SET deleted_at = :deletedAt, updated_at = :now WHERE id = :id")
    protected abstract suspend fun updateLink(id: String, deletedAt: Long?, now: Long)

    private fun operation(type: String, id: String, action: String, field: String?, value: String?, now: Long) =
        OperationEntity(Uuid.random().toString(), type, id, action, field, value, now, null)

    /** Создание с повторным использованием имени и назначение — одна транзакция. */
    @Transaction
    open suspend fun createAndAssign(cardId: String, name: String, now: Long): Boolean {
        val title = name.trim()
        if (title.isEmpty() || activeCardCount(cardId) == 0) return false
        val normalized = title.lowercase()
        val label = labelByName(normalized) ?: LabelEntity(Uuid.random().toString(), title, normalized, now, now, null).also {
            insertLabel(it)
            insertOperations(listOf(operation(EntityType.LABEL, it.id, OperationAction.CREATE, null, it.name, now),
                operation(EntityType.LABEL, it.id, OperationAction.SET, "normalized_name", it.normalizedName, now)))
        }
        return setAssigned(cardId, label.id, true, now)
    }

    @Transaction
    open suspend fun setAssigned(cardId: String, labelId: String, assigned: Boolean, now: Long): Boolean {
        if (activeCardCount(cardId) == 0 || activeLabel(labelId) == null) return false
        val current = link(cardId, labelId)
        if (current == null) {
            if (!assigned) return true
            val id = Uuid.random().toString()
            insertLink(CardLabelEntity(id, cardId, labelId, now, now, null))
            insertOperations(listOf(operation(EntityType.CARD_LABEL, id, OperationAction.CREATE, null, null, now),
                operation(EntityType.CARD_LABEL, id, OperationAction.SET, "card_id", cardId, now),
                operation(EntityType.CARD_LABEL, id, OperationAction.SET, "label_id", labelId, now)))
        } else if (assigned && current.deletedAt != null) {
            updateLink(current.id, null, now)
            insertOperations(listOf(operation(EntityType.CARD_LABEL, current.id, OperationAction.SET, "deleted_at", null, now)))
        } else if (!assigned && current.deletedAt == null) {
            updateLink(current.id, now, now)
            insertOperations(listOf(operation(EntityType.CARD_LABEL, current.id, OperationAction.DELETE, null, null, now)))
        }
        return true
    }
}
