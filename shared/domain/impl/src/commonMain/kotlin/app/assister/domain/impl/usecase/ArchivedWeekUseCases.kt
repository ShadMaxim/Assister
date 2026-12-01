package app.assister.domain.impl.usecase

import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.ObserveArchivedWeekCardsUseCase
import app.assister.domain.api.usecase.ObserveArchivedWeeksUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.datetime.LocalDate

@ContributesBinding(AppScope::class)
class DefaultObserveArchivedWeeksUseCase(private val repository: BoardRepository) : ObserveArchivedWeeksUseCase {
    override fun invoke(projectId: ProjectId) = repository.observeArchivedWeeks(projectId)
}

@ContributesBinding(AppScope::class)
class DefaultObserveArchivedWeekCardsUseCase(private val repository: BoardRepository) : ObserveArchivedWeekCardsUseCase {
    override fun invoke(projectId: ProjectId, weekStart: LocalDate) = repository.observeArchivedWeekCards(projectId, weekStart)
}

@ContributesBinding(AppScope::class)
class DefaultReturnArchivedCardUseCase(private val repository: BoardRepository) : app.assister.domain.api.usecase.ReturnArchivedCardUseCase {
    override suspend fun invoke(cardId: app.assister.domain.api.model.CardId) = repository.returnArchivedCard(cardId)
}

@ContributesBinding(AppScope::class)
class DefaultObserveMyWeekUseCase(private val repository: BoardRepository) : app.assister.domain.api.usecase.ObserveMyWeekUseCase {
    override fun invoke() = repository.observeMyWeek()
}

@ContributesBinding(AppScope::class)
class DefaultObserveInboxArchivedWeeksUseCase(private val repository: BoardRepository) : app.assister.domain.api.usecase.ObserveInboxArchivedWeeksUseCase {
    override fun invoke() = repository.observeInboxArchivedWeeks()
}

@ContributesBinding(AppScope::class)
class DefaultObserveInboxArchivedWeekCardsUseCase(private val repository: BoardRepository) : app.assister.domain.api.usecase.ObserveInboxArchivedWeekCardsUseCase {
    override fun invoke(weekStart: LocalDate) = repository.observeInboxArchivedWeekCards(weekStart)
}
