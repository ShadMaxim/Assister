package app.assister.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ChecklistItemEntity
import app.assister.core.database.entity.LabelEntity
import app.assister.core.database.entity.CardLabelEntity
import app.assister.core.database.entity.CardLinkEntity
import app.assister.core.database.entity.CardCommentEntity
import app.assister.core.database.entity.SyncDownloadRow
import app.assister.core.database.entity.SyncQueueEntity

@Dao
abstract class SyncDownloadDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun appendHistory(rows: List<OperationEntity>)


    @Query("SELECT * FROM sync_download_rows WHERE source = 'server' AND entity_type = :type AND entity_id IN (:ids)")
    abstract suspend fun confirmedRows(type: String, ids: List<String>): List<SyncDownloadRow>
    /** All nested DAO calls share this transaction. Network requests run outside it. */
    @Transaction
    open suspend fun write(action: suspend () -> Unit) = action()

    @Query("SELECT * FROM sync_download_rows WHERE source = :source AND entity_type = :type AND entity_id = :id")
    abstract suspend fun row(source: String, type: String, id: String): SyncDownloadRow?

    @Query(
        "SELECT * FROM sync_download_rows WHERE source = :source AND entity_type = :type AND " +
            "(:after IS NULL OR entity_id > :after) ORDER BY entity_id LIMIT :limit",
    )
    abstract suspend fun rows(source: String, type: String, after: String?, limit: Int): List<SyncDownloadRow>

    @Insert
    abstract suspend fun stage(rows: List<SyncDownloadRow>)

    @Upsert
    abstract suspend fun saveServerRow(row: SyncDownloadRow)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun saveLegacyRow(row: SyncDownloadRow)

    @Query("DELETE FROM sync_download_rows WHERE source = :source")
    abstract suspend fun clear(source: String)

    // Preserve knowledge of removals even if the server no longer includes a row in its snapshot.
    @Query(
        "INSERT INTO sync_download_rows(source, entity_type, entity_id, data, is_deleted, operation_id) " +
            "SELECT 'snapshot', server.entity_type, server.entity_id, NULL, 1, NULL " +
            "FROM sync_download_rows server WHERE server.source = 'server' AND NOT EXISTS " +
            "(SELECT 1 FROM sync_download_rows snapshot WHERE snapshot.source = 'snapshot' " +
            "AND snapshot.entity_type = server.entity_type AND snapshot.entity_id = server.entity_id)",
    )
    abstract suspend fun stageMissingServerRows()

    @Query("UPDATE sync_download_rows SET source = 'server' WHERE source = 'snapshot'")
    abstract suspend fun promoteSnapshot()

    @Query(
        "SELECT * FROM sync_queue WHERE account_id = :accountId AND workspace_id = :workspaceId " +
            "AND state = 'pending' AND sequence > :after ORDER BY sequence LIMIT :limit",
    )
    abstract suspend fun pending(accountId: String, workspaceId: String, after: Long, limit: Int): List<SyncQueueEntity>

    @Query("SELECT * FROM projects WHERE id = :id")
    abstract suspend fun project(id: String): ProjectEntity?

    @Upsert
    abstract suspend fun put(row: ProjectEntity)

    @Query("SELECT * FROM board_columns WHERE id = :id")
    abstract suspend fun column(id: String): ColumnEntity?

    @Upsert
    abstract suspend fun put(row: ColumnEntity)

    @Query("SELECT * FROM cards WHERE id = :id")
    abstract suspend fun card(id: String): CardEntity?

    @Upsert
    abstract suspend fun put(row: CardEntity)

    @Query("SELECT * FROM checklist_items WHERE id = :id")
    abstract suspend fun item(id: String): ChecklistItemEntity?

    @Upsert
    abstract suspend fun put(row: ChecklistItemEntity)

    @Query("SELECT * FROM labels WHERE id = :id")
    abstract suspend fun label(id: String): LabelEntity?

    @Upsert
    abstract suspend fun put(row: LabelEntity)

    @Query("SELECT * FROM card_labels WHERE id = :id")
    abstract suspend fun assignment(id: String): CardLabelEntity?

    @Upsert
    abstract suspend fun put(row: CardLabelEntity)

    @Query("SELECT * FROM card_links WHERE id = :id")
    abstract suspend fun link(id: String): CardLinkEntity?

    @Upsert
    abstract suspend fun put(row: CardLinkEntity)

    @Query("SELECT * FROM card_comments WHERE id = :id")
    abstract suspend fun comment(id: String): CardCommentEntity?

    @Upsert
    abstract suspend fun put(row: CardCommentEntity)

    @Query("SELECT * FROM labels WHERE normalized_name = :name")
    abstract suspend fun labelByName(name: String): LabelEntity?

    @Query("SELECT * FROM card_labels WHERE card_id = :card AND label_id = :label")
    abstract suspend fun assignmentByPair(card: String, label: String): CardLabelEntity?

    @Query("SELECT * FROM cards WHERE recurrence_id = :template AND recurrence_week_start = :week")
    abstract suspend fun recurringCard(template: String, week: String): CardEntity?

    @Query("SELECT * FROM cards WHERE column_id = :column AND deleted_at IS NULL")
    abstract suspend fun cardsInColumn(column: String): List<CardEntity>

    @Query("UPDATE cards SET deleted_at = :at, updated_at = :at WHERE deleted_at IS NULL AND column_id IN (SELECT id FROM board_columns WHERE project_id = :project)")
    abstract suspend fun deleteProjectCards(project: String, at: Long)

    @Query("UPDATE board_columns SET deleted_at = :at, updated_at = :at WHERE deleted_at IS NULL AND project_id = :project")
    abstract suspend fun deleteProjectColumns(project: String, at: Long)

    @Query("SELECT id FROM board_columns WHERE project_id=:project UNION SELECT id FROM cards WHERE column_id IN (SELECT id FROM board_columns WHERE project_id=:project)")
    abstract suspend fun projectChildren(project: String): List<String>

    @Query("DELETE FROM projects WHERE id = :id")
    abstract suspend fun removeProject(id: String)

    @Query("DELETE FROM board_columns WHERE id = :id")
    abstract suspend fun removeColumn(id: String)

    @Query("DELETE FROM checklist_items WHERE id = :id")
    abstract suspend fun removeItem(id: String)

    @Query("DELETE FROM card_comments WHERE id = :id")
    abstract suspend fun removeComment(id: String)

    @Query("DELETE FROM card_links WHERE id = :id")
    abstract suspend fun removeLink(id: String)

    @Query("DELETE FROM cards WHERE id = :id")
    abstract suspend fun removeCard(id: String)

    @Query("DELETE FROM card_labels WHERE id = :id")
    abstract suspend fun removeAssignment(id: String)

    @Query("DELETE FROM labels WHERE id = :id")
    abstract suspend fun removeLabel(id: String)
}
