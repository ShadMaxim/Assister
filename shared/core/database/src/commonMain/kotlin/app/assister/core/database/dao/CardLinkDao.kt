@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)
package app.assister.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import app.assister.core.database.entity.CardLinkEntity
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow

@Dao
abstract class CardLinkDao {
    @Query("SELECT card_links.* FROM card_links JOIN cards ON cards.id = card_links.card_id JOIN board_columns ON board_columns.id = cards.column_id WHERE board_columns.project_id = :projectId AND card_links.deleted_at IS NULL AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL ORDER BY card_links.sort_key, card_links.id")
    abstract fun observeProjectLinks(projectId: String): Flow<List<CardLinkEntity>>
    @Query("SELECT * FROM card_links WHERE id = :id AND deleted_at IS NULL")
    protected abstract suspend fun liveLink(id: String): CardLinkEntity?
    @Query("SELECT COUNT(*) FROM cards JOIN board_columns ON board_columns.id = cards.column_id JOIN projects ON projects.id = board_columns.project_id WHERE cards.id = :cardId AND cards.deleted_at IS NULL AND cards.archived_week_start IS NULL AND board_columns.deleted_at IS NULL AND projects.deleted_at IS NULL AND projects.archived_at IS NULL")
    protected abstract suspend fun activeCardCount(cardId: String): Int
    @Query("SELECT sort_key FROM card_links WHERE card_id = :cardId AND deleted_at IS NULL ORDER BY sort_key DESC, id DESC LIMIT 1")
    protected abstract suspend fun lastKey(cardId: String): String?
    @Insert protected abstract suspend fun insertLink(link: CardLinkEntity)
    @Insert protected abstract suspend fun insertOperations(ops: List<OperationEntity>)
    @Query("UPDATE card_links SET title = :title, url = :url, updated_at = :now WHERE id = :id")
    protected abstract suspend fun updateLink(id: String, title: String, url: String, now: Long)
    @Query("UPDATE card_links SET deleted_at = :now, updated_at = :now WHERE id = :id")
    protected abstract suspend fun markDeleted(id: String, now: Long)
    private fun op(id: String, action: String, field: String?, value: String?, now: Long) = OperationEntity(
        Uuid.random().toString(), EntityType.CARD_LINK, id, action, field, value, now, null)

    @Transaction
    open suspend fun append(id: String, cardId: String, title: String, url: String, now: Long, nextKey: (String?) -> String): Boolean {
        if (title.isBlank() || url.isBlank() || activeCardCount(cardId) == 0) return false
        val key = nextKey(lastKey(cardId))
        insertLink(CardLinkEntity(id, cardId, title, url, key, now, now, null))
        insertOperations(listOf(
            op(id, OperationAction.CREATE, null, title, now),
            op(id, OperationAction.SET, "card_id", cardId, now),
            op(id, OperationAction.SET, "url", url, now),
            op(id, OperationAction.SET, "sort_key", key, now),
        ))
        return true
    }
    @Transaction
    open suspend fun edit(id: String, title: String, url: String, now: Long): Boolean {
        val link = liveLink(id) ?: return false
        if (title.isBlank() || url.isBlank() || activeCardCount(link.cardId) == 0) return false
        val ops = buildList {
            if (title != link.title) add(op(id, OperationAction.SET, "title", title, now))
            if (url != link.url) add(op(id, OperationAction.SET, "url", url, now))
        }
        if (ops.isEmpty()) return true
        updateLink(id, title, url, now); insertOperations(ops); return true
    }
    @Transaction
    open suspend fun delete(id: String, now: Long): Boolean {
        val link = liveLink(id) ?: return false
        if (activeCardCount(link.cardId) == 0) return false
        markDeleted(id, now); insertOperations(listOf(op(id, OperationAction.DELETE, null, null, now))); return true
    }
}
