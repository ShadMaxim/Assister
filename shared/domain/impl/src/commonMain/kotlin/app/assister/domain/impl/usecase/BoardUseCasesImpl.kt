package app.assister.domain.impl.usecase

import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.AddCardUseCase
import app.assister.domain.api.usecase.AddColumnUseCase
import app.assister.domain.api.usecase.CreateProjectUseCase
import app.assister.domain.api.usecase.GetCurrentWeekUseCase
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.impl.week.WeekCalendar
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow

@ContributesBinding(AppScope::class)
class DefaultObserveProjectsUseCase(
    private val repository: BoardRepository,
) : ObserveProjectsUseCase {
    override fun invoke(): Flow<List<Project>> = repository.observeProjects()
}

@ContributesBinding(AppScope::class)
class DefaultObserveBoardUseCase(
    private val repository: BoardRepository,
) : ObserveBoardUseCase {
    override fun invoke(projectId: ProjectId): Flow<Board?> = repository.observeBoard(projectId)
}

@ContributesBinding(AppScope::class)
class DefaultCreateProjectUseCase(
    private val repository: BoardRepository,
) : CreateProjectUseCase {
    override suspend fun invoke(name: String): ProjectId {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Имя проекта не может быть пустым" }
        return repository.createProject(trimmed)
    }
}

@ContributesBinding(AppScope::class)
class DefaultAddColumnUseCase(
    private val repository: BoardRepository,
) : AddColumnUseCase {
    override suspend fun invoke(projectId: ProjectId, title: String) {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "Название колонки не может быть пустым" }
        repository.addColumn(projectId, trimmed)
    }
}

@ContributesBinding(AppScope::class)
class DefaultAddCardUseCase(
    private val repository: BoardRepository,
) : AddCardUseCase {
    override suspend fun invoke(columnId: ColumnId, title: String) {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "Заголовок карточки не может быть пустым" }
        repository.addCard(columnId, trimmed)
    }
}

@ContributesBinding(AppScope::class)
class DefaultSetCardDoneUseCase(
    private val repository: BoardRepository,
) : SetCardDoneUseCase {
    override suspend fun invoke(cardId: CardId, isDone: Boolean) = repository.setCardDone(cardId, isDone)
}

@ContributesBinding(AppScope::class)
class DefaultGetCurrentWeekUseCase(
    private val clock: Clock,
    private val timeZoneProvider: AccountTimeZoneProvider,
) : GetCurrentWeekUseCase {
    override fun invoke(): WeekPeriod = WeekCalendar.periodAt(clock.now(), timeZoneProvider.current())
}
