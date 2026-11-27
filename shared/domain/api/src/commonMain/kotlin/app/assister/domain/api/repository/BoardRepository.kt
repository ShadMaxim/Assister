package app.assister.domain.api.repository

import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import kotlinx.coroutines.flow.Flow

/**
 * Хранилище проектов, колонок и карточек. Внедряется только в use case, не в компоненты и сторы.
 * Изменения сразу видны в потоках `observe*`.
 */
interface BoardRepository {
    fun observeProjects(): Flow<List<Project>>

    /** Доска проекта или `null`, если проекта нет. */
    fun observeBoard(projectId: ProjectId): Flow<Board?>

    /** Создаёт проект с системными колонками «Текущая неделя», «Следующая неделя» и «Позже». */
    suspend fun createProject(name: String): ProjectId

    suspend fun addColumn(projectId: ProjectId, title: String)

    suspend fun addCard(columnId: ColumnId, title: String)

    suspend fun setCardDone(cardId: CardId, isDone: Boolean)
}
