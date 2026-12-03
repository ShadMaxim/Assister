package app.assister.domain.impl.usecase

import app.assister.core.files.FileWriter
import app.assister.core.platform.AppInfo
import app.assister.domain.api.export.ExportProfileResult
import app.assister.domain.api.repository.ProfileExportRepository
import app.assister.domain.api.usecase.ExportProfileUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

@ContributesBinding(AppScope::class)
class DefaultExportProfileUseCase(
    private val repository: ProfileExportRepository,
    private val writer: FileWriter,
    private val appInfo: AppInfo,
    private val clock: Clock,
) : ExportProfileUseCase {
    override suspend fun invoke(destinationPath: String): ExportProfileResult = try {
        val json = repository.buildJson(clock.now(), appInfo.version)
        writer.writeText(destinationPath, json)
        ExportProfileResult.Success(destinationPath)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ExportProfileResult.Failure(e.message)
    }
}
