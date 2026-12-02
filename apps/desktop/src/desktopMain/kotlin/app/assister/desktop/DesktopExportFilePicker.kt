package app.assister.desktop

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.export.AppVersionProvider
import app.assister.domain.api.export.ExportFilePicker
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.withContext

/** Системный диалог сохранения macOS; кнопка выгрузки в D-Settings подключается в L06. */
@ContributesBinding(AppScope::class)
class DesktopExportFilePicker(private val dispatchers: AppDispatchers) : ExportFilePicker {
    override suspend fun pick(suggestedName: String): String? = withContext(dispatchers.main) {
        val dialog = FileDialog(null as Frame?, "Выгрузить данные", FileDialog.SAVE)
        dialog.file = suggestedName
        dialog.isVisible = true
        val file = dialog.file ?: return@withContext null
        File(dialog.directory, file).path
    }
}

@ContributesBinding(AppScope::class)
class DesktopAppVersionProvider : AppVersionProvider {
    override fun version(): String = System.getProperty("jpackage.app-version") ?: "dev"
}
