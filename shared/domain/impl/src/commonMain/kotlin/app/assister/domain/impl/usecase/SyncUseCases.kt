package app.assister.domain.impl.usecase

import app.assister.domain.api.model.ConflictAction
import app.assister.domain.api.repository.SyncRepository
import app.assister.domain.api.usecase.*
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DefaultObserveSyncStatusUseCase(private val repository: SyncRepository) : ObserveSyncStatusUseCase {
    override fun invoke() = repository.status()
}

@ContributesBinding(AppScope::class)
class DefaultObserveUnsentChangesUseCase(private val repository: SyncRepository) : ObserveUnsentChangesUseCase {
    override fun invoke() = repository.changes()
}

@ContributesBinding(AppScope::class)
class DefaultObserveSyncHistoryUseCase(private val repository: SyncRepository) : ObserveSyncHistoryUseCase {
    override fun invoke() = repository.history()
}

@ContributesBinding(AppScope::class)
class DefaultSynchronizeUseCase(private val repository: SyncRepository) : SynchronizeUseCase {
    override suspend fun invoke() = repository.synchronize()
}

@ContributesBinding(AppScope::class)
class DefaultRetrySyncOperationUseCase(private val repository: SyncRepository) : RetrySyncOperationUseCase {
    override suspend fun invoke(operationId: String) = repository.retry(operationId)
}


@ContributesBinding(AppScope::class)
class DefaultResolveCardConflictUseCase(private val repository: SyncRepository) : ResolveCardConflictUseCase {
    override suspend fun invoke(operationId: String, action: ConflictAction) = repository.resolve(operationId, action)
}

@ContributesBinding(AppScope::class)
class DefaultSetAutomaticSyncUseCase(private val repository: SyncRepository) : SetAutomaticSyncUseCase {
    override suspend fun invoke(enabled: Boolean) = repository.setAutomatic(enabled)
}

@ContributesBinding(AppScope::class)
class DefaultMonitorAutomaticSyncUseCase(private val repository: SyncRepository) : MonitorAutomaticSyncUseCase {
    override suspend fun invoke() = repository.monitorAutomatic()
}
