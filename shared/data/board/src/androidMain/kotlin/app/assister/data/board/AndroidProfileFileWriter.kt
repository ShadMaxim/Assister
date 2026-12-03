package app.assister.data.board

import android.content.Context
import android.net.Uri
import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.export.ProfileFileWriter
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.withContext

/** Пишет во временный файл рядом с целью и заменяет цель одним перемещением: частичного результата не остаётся. */
@ContributesBinding(AppScope::class)
class AndroidProfileFileWriter(private val context: Context, private val dispatchers: AppDispatchers) : ProfileFileWriter {
    override suspend fun write(path: String, content: String): Unit = withContext(dispatchers.io) {
        if (path.startsWith("content://")) {
            context.contentResolver.openOutputStream(Uri.parse(path), "wt").use { output ->
                requireNotNull(output) { "Не удалось открыть выбранное место" }
                output.writer(Charsets.UTF_8).use { it.write(content) }
            }
            return@withContext
        }
        val target = Path.of(path).toAbsolutePath()
        val temp = Files.createTempFile(requireNotNull(target.parent), ".assister-export-", ".tmp")
        try {
            Files.write(temp, content.toByteArray(Charsets.UTF_8))
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
