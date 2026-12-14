package app.assister.domain.api.repository

import app.assister.domain.api.model.ImportAction
import app.assister.domain.api.model.ImportResult

interface ProfileImportRepository {
    suspend fun prepare(action: ImportAction): ImportResult
}
