package app.assister.data.prototype

import app.assister.core.coroutines.AppDispatchers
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
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * [BoardRepository] поверх базы прототипа. Все обращения к базе идут через один поток,
 * после каждой записи потоки `observe*` перечитывают данные.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class PrototypeBoardRepository(
    private val database: PrototypeDatabase,
    dispatchers: AppDispatchers,
) : BoardRepository {

    private val databaseDispatcher = dispatchers.io.limitedParallelism(1)
    private val revision = MutableStateFlow(0L)

    override fun observeProjects(): Flow<List<Project>> =
        revision.map { database.projects().map { (id, name) -> Project(ProjectId(id), name) } }
            .flowOn(databaseDispatcher)

    override fun observeBoard(projectId: ProjectId): Flow<Board?> =
        revision.map { readBoard(projectId) }.flowOn(databaseDispatcher)

    override suspend fun createProject(name: String): ProjectId =
        write { ProjectId(database.createProject(name)) }

    override suspend fun addColumn(projectId: ProjectId, title: String) =
        write { database.addColumn(projectId.value, title) }

    override suspend fun addCard(columnId: ColumnId, title: String) =
        write { database.addCard(columnId.value, title) }

    override suspend fun setCardDone(cardId: CardId, isDone: Boolean) =
        write { database.setDone(cardId.value, isDone) }

    private suspend fun <T> write(block: () -> T): T {
        val result = withContext(databaseDispatcher) { block() }
        revision.update { it + 1 }
        return result
    }

    private fun readBoard(projectId: ProjectId): Board? {
        val name = database.projectName(projectId.value) ?: return null
        val cardsByColumn = database.cards(projectId.value).groupBy { it.columnId }
        return Board(
            project = Project(projectId, name),
            columns = database.columns(projectId.value).map { column ->
                BoardColumn(
                    id = ColumnId(column.id),
                    title = column.title,
                    kind = kindOf(column),
                    cards = cardsByColumn[column.id].orEmpty().map { Card(CardId(it.id), it.title, it.isDone) },
                )
            },
        )
    }

    /**
     * В прототипе назначение колонки не хранится: системные колонки узнаются
     * по названию на своей позиции 0–2, остальные считаются пользовательскими.
     */
    private fun kindOf(column: PrototypeDatabase.ColumnRow): ColumnKind =
        when {
            column.position == 0 && column.title == PrototypeDatabase.DEFAULT_COLUMNS[0] -> ColumnKind.CurrentWeek
            column.position == 1 && column.title == PrototypeDatabase.DEFAULT_COLUMNS[1] -> ColumnKind.NextWeek
            column.position == 2 && column.title == PrototypeDatabase.DEFAULT_COLUMNS[2] -> ColumnKind.Later
            else -> ColumnKind.Custom
        }
}

@BindingContainer
@ContributesTo(AppScope::class)
object PrototypeDataBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun database(): PrototypeDatabase = PrototypeDatabase.open(PrototypeDatabase.defaultFile())
}
