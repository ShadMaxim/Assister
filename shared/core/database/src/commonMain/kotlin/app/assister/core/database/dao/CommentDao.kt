@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)
package app.assister.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import app.assister.core.database.entity.CardCommentEntity
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow

@Dao
abstract class CommentDao {
    @Query("SELECT card_comments.* FROM card_comments JOIN cards ON cards.id = card_comments.card_id JOIN board_columns ON board_columns.id = cards.column_id WHERE board_columns.project_id = :projectId AND card_comments.deleted_at IS NULL AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL ORDER BY card_comments.created_at, card_comments.id")
    abstract fun observeProjectComments(projectId: String): Flow<List<CardCommentEntity>>
    @Query("SELECT COUNT(*) FROM cards JOIN board_columns ON board_columns.id = cards.column_id JOIN projects ON projects.id = board_columns.project_id WHERE cards.id = :cardId AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL AND projects.archived_at IS NULL")
    protected abstract suspend fun activeCardCount(cardId: String): Int
    @Insert protected abstract suspend fun insertComment(comment: CardCommentEntity)
    @Insert protected abstract suspend fun insertOperations(operations: List<OperationEntity>)

    @Transaction
    open suspend fun add(comment: CardCommentEntity): Boolean {
        if (comment.text.isBlank() || comment.authorId.isBlank() || comment.deletedAt != null || activeCardCount(comment.cardId) == 0) return false
        fun op(action: String, field: String?, value: String?) = OperationEntity(
            id = Uuid.random().toString(),
            entityType = EntityType.CARD_COMMENT,
            entityId = comment.id,
            action = action,
            field = field,
            value = value,
            createdAt = comment.createdAt,
            syncedAt = null,
        )
        insertComment(comment)
        insertOperations(listOf(
            op(OperationAction.CREATE, null, comment.text),
            op(OperationAction.SET, "card_id", comment.cardId),
            op(OperationAction.SET, "author_id", comment.authorId),
            op(OperationAction.SET, "created_at", comment.createdAt.toString()),
        ))
        return true
    }
}
