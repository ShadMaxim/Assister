package app.assister.domain.api.usecase

import app.assister.domain.api.model.*
import kotlinx.coroutines.flow.Flow

fun interface ObserveSyncStatusUseCase {
    operator fun invoke(): Flow<SyncStatus>
}
