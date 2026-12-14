package app.assister.domain.impl.usecase

import app.assister.domain.api.model.ImportAction
import app.assister.domain.api.repository.ProfileImportRepository
import app.assister.domain.api.usecase.PrepareProfileImportUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DefaultPrepareProfileImportUseCase(
    private val repository: ProfileImportRepository,
) : PrepareProfileImportUseCase {
    override suspend fun invoke(action: ImportAction) = repository.prepare(action)
}
