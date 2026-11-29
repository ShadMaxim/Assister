package app.assister.domain.impl.usecase

import app.assister.domain.api.repository.BoardPreferencesRepository
import app.assister.domain.api.usecase.ObserveHideCompletedUseCase
import app.assister.domain.api.usecase.SetHideCompletedUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DefaultObserveHideCompletedUseCase(private val repository: BoardPreferencesRepository) : ObserveHideCompletedUseCase {
    override fun invoke() = repository.observeHideCompleted()
}

@ContributesBinding(AppScope::class)
class DefaultSetHideCompletedUseCase(private val repository: BoardPreferencesRepository) : SetHideCompletedUseCase {
    override suspend fun invoke(value: Boolean) = repository.setHideCompleted(value)
}
