package app.assister.core.files.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.files.FilePicker
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.withContext

/** Системный диалог сохранения AWT: на macOS — NSSavePanel, на Windows — диалог проводника. */
@ContributesBinding(AppScope::class)
class DesktopFilePicker(private val dispatchers: AppDispatchers) : FilePicker {
    override suspend fun pickSaveLocation(suggestedName: String): String? = withContext(dispatchers.main) {
        val dialog = FileDialog(null as Frame?, "Выгрузить данные", FileDialog.SAVE)
        dialog.file = suggestedName
        dialog.isVisible = true
        val file = dialog.file ?: return@withContext null
        File(dialog.directory, file).path
    }
}
