package app.assister.data.board

import app.assister.core.database.dao.BoardDao
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.ColumnKindValue
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.BoardColumn
import app.assister.domain.api.model.Card
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.repository.BoardRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/**
 * [BoardRepository] на Room. Каждая запись идёт одной транзакцией вместе с операцией
 * в журнале — он станет очередью синхронизации и историей карточки.
 */
@ContributesBinding(AppScope::class)
class RoomBoardRepository(
    private val dao: BoardDao,
    private val clock: Clock,
) : BoardRepository {

    override fun observeProjects(): Flow<List<Project>> =
        dao.observeProjects().map { projects -> projects.map { Project(ProjectId(it.id), it.name) } }

    override fun observeBoard(projectId: ProjectId): Flow<Board?> =
        combine(
            dao.observeProject(projectId.value),
            dao.observeColumns(projectId.value),
            dao.observeCards(projectId.value),
        ) { project, columns, cards ->
            project?.let { toBoard(it, columns, cards) }
        }

    override suspend fun createProject(name: String): ProjectId {
        val now = clock.now().toEpochMilliseconds()
        val project = ProjectEntity(
            id = newId(),
            name = name,
            sortKey = SortKeys.after(dao.lastProjectSortKey()),
            isPinned = false,
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )
        val columns = SYSTEM_COLUMNS.zip(SortKeys.sequence(SYSTEM_COLUMNS.size)) { (title, kind), sortKey ->
            ColumnEntity(
                id = newId(),
                projectId = project.id,
                title = title,
                kind = kind,
                sortKey = sortKey,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
        }
        val operations = listOf(createOperation(EntityType.PROJECT, project.id, name, now)) +
            columns.map { createOperation(EntityType.COLUMN, it.id, it.title, now) }
        dao.createProject(project, columns, operations)
        return ProjectId(project.id)
    }

    override suspend fun addColumn(projectId: ProjectId, title: String) {
        val now = clock.now().toEpochMilliseconds()
        val column = ColumnEntity(
            id = newId(),
            projectId = projectId.value,
            title = title,
            kind = ColumnKindValue.CUSTOM,
            sortKey = SortKeys.after(dao.lastColumnSortKey(projectId.value)),
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )
        dao.addColumn(column, createOperation(EntityType.COLUMN, column.id, title, now))
    }

    override suspend fun addCard(columnId: ColumnId, title: String) {
        val now = clock.now().toEpochMilliseconds()
        val card = CardEntity(
            id = newId(),
            columnId = columnId.value,
            title = title,
            description = "",
            sortKey = SortKeys.after(dao.lastCardSortKey(columnId.value)),
            isDone = false,
            doneAt = null,
            deadline = null,
            carryCount = 0,
            archivedWeekStart = null,
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )
        dao.addCard(card, createOperation(EntityType.CARD, card.id, title, now))
    }

    override suspend fun setCardDone(cardId: CardId, isDone: Boolean) {
        val now = clock.now().toEpochMilliseconds()
        val operation = OperationEntity(
            id = newId(),
            entityType = EntityType.CARD,
            entityId = cardId.value,
            action = OperationAction.SET,
            field = "is_done",
            value = isDone.toString(),
            createdAt = now,
            syncedAt = null,
        )
        dao.setCardDone(cardId.value, isDone, doneAt = if (isDone) now else null, updatedAt = now, operation = operation)
    }

    private fun toBoard(project: ProjectEntity, columns: List<ColumnEntity>, cards: List<CardEntity>): Board {
        val cardsByColumn = cards.groupBy { it.columnId }
        return Board(
            project = Project(ProjectId(project.id), project.name),
            columns = columns.map { column ->
                BoardColumn(
                    id = ColumnId(column.id),
                    title = column.title,
                    kind = column.kind.toColumnKind(),
                    cards = cardsByColumn[column.id].orEmpty().map { Card(CardId(it.id), it.title, it.isDone) },
                )
            },
        )
    }

    private fun createOperation(entityType: String, entityId: String, value: String, now: Long) = OperationEntity(
        id = newId(),
        entityType = entityType,
        entityId = entityId,
        action = OperationAction.CREATE,
        field = null,
        value = value,
        createdAt = now,
        syncedAt = null,
    )

    private fun newId(): String = Uuid.random().toString()

    companion object {
        /** Системные колонки нового проекта в порядке доски. */
        val SYSTEM_COLUMNS = listOf(
            "Текущая неделя" to ColumnKindValue.CURRENT_WEEK,
            "Следующая неделя" to ColumnKindValue.NEXT_WEEK,
            "Позже" to ColumnKindValue.LATER,
        )
    }
}

internal fun String.toColumnKind(): ColumnKind =
    when (this) {
        ColumnKindValue.CURRENT_WEEK -> ColumnKind.CurrentWeek
        ColumnKindValue.NEXT_WEEK -> ColumnKind.NextWeek
        ColumnKindValue.LATER -> ColumnKind.Later
        else -> ColumnKind.Custom
    }
