package app.assister.domain.impl.usecase

import app.assister.domain.api.repository.BoardPreferencesRepository
import app.assister.domain.api.usecase.ObserveHideCompletedUseCase
import app.assister.domain.api.usecase.SetHideCompletedUseCase
import app.assister.domain.api.usecase.ObserveWeeklyTargetUseCase
import app.assister.domain.api.usecase.SetWeeklyTargetUseCase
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

@ContributesBinding(AppScope::class)
class DefaultObserveWeeklyTargetUseCase(private val repository: BoardPreferencesRepository) : ObserveWeeklyTargetUseCase {
    override fun invoke() = repository.observeWeeklyTarget()
}

@ContributesBinding(AppScope::class)
class DefaultSetWeeklyTargetUseCase(private val repository: BoardPreferencesRepository) : SetWeeklyTargetUseCase {
    override suspend fun invoke(value: Int?) = repository.setWeeklyTarget(value)
}
