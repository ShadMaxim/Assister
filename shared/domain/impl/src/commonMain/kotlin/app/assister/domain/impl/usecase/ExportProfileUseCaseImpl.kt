package app.assister.domain.impl.usecase

import app.assister.domain.api.export.AppVersionProvider
import app.assister.domain.api.export.ExportProfileResult
import app.assister.domain.api.export.ProfileFileWriter
import app.assister.domain.api.repository.ProfileExportRepository
import app.assister.domain.api.usecase.ExportProfileUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

@ContributesBinding(AppScope::class)
class DefaultExportProfileUseCase(
    private val repository: ProfileExportRepository,
    private val writer: ProfileFileWriter,
    private val appVersion: AppVersionProvider,
    private val clock: Clock,
) : ExportProfileUseCase {
    override suspend fun invoke(destinationPath: String): ExportProfileResult = try {
        val json = repository.buildJson(clock.now(), appVersion.version())
        writer.write(destinationPath, json)
        ExportProfileResult.Success(destinationPath)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ExportProfileResult.Failure(e.message)
    }
}
