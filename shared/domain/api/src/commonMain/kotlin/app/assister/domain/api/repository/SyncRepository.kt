package app.assister.domain.api.repository

import app.assister.domain.api.model.*
import kotlinx.coroutines.flow.Flow

interface SyncRepository {
    fun status(): Flow<SyncStatus>
    fun changes(): Flow<List<UnsentChange>>
    fun history(): Flow<List<SyncSession>>
    suspend fun synchronize(): SyncOutcome?
    suspend fun resolve(operationId: String, action: ConflictAction): ConflictResult
    suspend fun retry(operationId: String): Unit
}
