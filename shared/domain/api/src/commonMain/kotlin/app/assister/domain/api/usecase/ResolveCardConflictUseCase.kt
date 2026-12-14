package app.assister.domain.api.usecase

import app.assister.domain.api.model.ConflictAction
import app.assister.domain.api.model.ConflictResult

fun interface ResolveCardConflictUseCase {
    operator suspend fun invoke(operationId: String, action: ConflictAction): ConflictResult
}
