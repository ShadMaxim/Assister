package app.assister.domain.impl.usecase

import app.assister.domain.api.model.CardSource
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.AddInboxCardUseCase
import app.assister.domain.api.usecase.ObserveInboxArchiveUseCase
import app.assister.domain.api.usecase.ObserveInboxUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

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
