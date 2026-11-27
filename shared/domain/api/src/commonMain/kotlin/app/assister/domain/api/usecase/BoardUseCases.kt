package app.assister.domain.api.usecase

import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.WeekPeriod
import kotlinx.coroutines.flow.Flow

interface ObserveProjectsUseCase {
    operator fun invoke(): Flow<List<Project>>
}

interface ObserveBoardUseCase {
    operator fun invoke(projectId: ProjectId): Flow<Board?>
}

interface CreateProjectUseCase {
    /** Пустое после обрезки пробелов имя — ошибка вызывающего кода. */
    suspend operator fun invoke(name: String): ProjectId
}

interface AddColumnUseCase {
    suspend operator fun invoke(projectId: ProjectId, title: String)
}

interface AddCardUseCase {
    suspend operator fun invoke(columnId: ColumnId, title: String)
}

interface SetCardDoneUseCase {
    suspend operator fun invoke(cardId: CardId, isDone: Boolean)
}

/** Текущая плановая неделя в часовом поясе аккаунта. */
interface GetCurrentWeekUseCase {
    operator fun invoke(): WeekPeriod
}
