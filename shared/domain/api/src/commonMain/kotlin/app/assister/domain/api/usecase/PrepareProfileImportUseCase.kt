package app.assister.domain.api.usecase

import app.assister.domain.api.model.ImportAction
import app.assister.domain.api.model.ImportResult

fun interface PrepareProfileImportUseCase {
    suspend operator fun invoke(action: ImportAction): ImportResult
}
