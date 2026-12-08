package app.assister.domain.impl.usecase

import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.InboxDeadlineChange
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.AddInboxCardUseCase
import app.assister.domain.api.usecase.MoveInboxCardUseCase
import app.assister.domain.api.usecase.ObserveInboxColumnsUseCase
import app.assister.domain.api.usecase.SetInboxCardDeadlineUseCase
import app.assister.domain.api.usecase.ObserveInboxArchiveUseCase
import app.assister.domain.api.usecase.ObserveInboxUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.datetime.LocalDate

@ContributesBinding(AppScope::class)
class DefaultAddInboxCardUseCase(private val repository: BoardRepository) : AddInboxCardUseCase {
    override suspend fun invoke(title: String, source: CardSource) = repository.addInboxCard(title.trim(), source)
}

@ContributesBinding(AppScope::class)
class DefaultObserveInboxUseCase(private val repository: BoardRepository) : ObserveInboxUseCase {
    override fun invoke() = repository.observeInbox()
}

@ContributesBinding(AppScope::class)
class DefaultObserveInboxArchiveUseCase(private val repository: BoardRepository) : ObserveInboxArchiveUseCase {
    override fun invoke() = repository.observeInboxArchive()
}

@ContributesBinding(AppScope::class)
class DefaultObserveInboxColumnsUseCase(private val repository: BoardRepository) : ObserveInboxColumnsUseCase {
    override fun invoke(projectId: ProjectId) = repository.observeInboxColumns(projectId)
}

@ContributesBinding(AppScope::class)
class DefaultSetInboxCardDeadlineUseCase(private val repository: BoardRepository) : SetInboxCardDeadlineUseCase {
    override suspend fun invoke(cardId: CardId, deadline: LocalDate?) = repository.setInboxCardDeadline(cardId, deadline)
    override suspend fun withTime(cardId: CardId, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?) = repository.setInboxCardDeadlineWithTime(cardId, deadline, time)
}

@ContributesBinding(AppScope::class)
class DefaultMoveInboxCardUseCase(private val repository: BoardRepository) : MoveInboxCardUseCase {
    override suspend fun invoke(cardId: CardId, projectId: ProjectId, columnId: ColumnId, deadline: InboxDeadlineChange) =
        repository.moveInboxCard(cardId, projectId, columnId, deadline)
}
