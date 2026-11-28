package app.assister.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.MetaEntity
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.ProjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class BoardDao {

    @Query("SELECT * FROM projects WHERE deleted_at IS NULL ORDER BY sort_key")
    abstract fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId AND deleted_at IS NULL")
    abstract fun observeProject(projectId: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM board_columns WHERE project_id = :projectId AND deleted_at IS NULL ORDER BY sort_key")
    abstract fun observeColumns(projectId: String): Flow<List<ColumnEntity>>

    /** Карточки на доске проекта: без удалённых и без ушедших в архив. */
    @Query(
        "SELECT cards.* FROM cards JOIN board_columns ON board_columns.id = cards.column_id " +
            "WHERE board_columns.project_id = :projectId AND cards.deleted_at IS NULL " +
            "AND cards.archived_week_start IS NULL ORDER BY cards.sort_key",
    )
    abstract fun observeCards(projectId: String): Flow<List<CardEntity>>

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

    @Query("UPDATE cards SET is_done = :isDone, done_at = :doneAt, updated_at = :updatedAt WHERE id = :cardId")
    protected abstract suspend fun updateCardDone(cardId: String, isDone: Boolean, doneAt: Long?, updatedAt: Long)

    @Insert
    protected abstract suspend fun insertProjects(projects: List<ProjectEntity>)

    @Insert
    protected abstract suspend fun insertColumns(columns: List<ColumnEntity>)

    @Insert
    protected abstract suspend fun insertCards(cards: List<CardEntity>)

    @Insert
    protected abstract suspend fun insertOperations(operations: List<OperationEntity>)

    @Insert
    protected abstract suspend fun insertMeta(meta: MetaEntity)

    /** Новый проект с его колонками и операциями — одной транзакцией. */
    @Transaction
    open suspend fun createProject(project: ProjectEntity, columns: List<ColumnEntity>, operations: List<OperationEntity>) {
        insertProjects(listOf(project))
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
        insertOperations(listOf(operation))
    }

    @Transaction
    open suspend fun setCardDone(cardId: String, isDone: Boolean, doneAt: Long?, updatedAt: Long, operation: OperationEntity) {
        updateCardDone(cardId, isDone, doneAt, updatedAt)
        insertOperations(listOf(operation))
    }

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
        insertMeta(marker)
    }

    @Insert
    abstract suspend fun putMeta(meta: MetaEntity)
}
