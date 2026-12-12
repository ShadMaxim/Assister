package app.assister.data.prototype

import app.assister.core.platform.AppDirectories
import app.assister.core.database.DatabaseProfile
import app.assister.core.startup.StartupOrder
import app.assister.core.startup.StartupStep
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import java.nio.file.Path

/**
 * Переносит данные первого прототипа до первого чтения базы. При сбое транзакция откатывается,
 * файл прототипа не меняется, следующий запуск повторит перенос.
 */
@ContributesIntoSet(AppScope::class)
class PrototypeImportStep(
    private val prototypeImport: PrototypeImport,
    private val directories: AppDirectories,
    private val profile: DatabaseProfile,
) : StartupStep {
    override val name = "Перенос данных прототипа"
    override val order = StartupOrder.PROTOTYPE_IMPORT

    override suspend fun run(): String {
        if (profile !is DatabaseProfile.Local) return "импорт прототипа доступен только локальному профилю"
        val prototypeFile = directories.prototypeFile ?: return "базы прототипа на этой платформе нет"
        return prototypeImport.importIfNeeded(Path.of(prototypeFile)).toString()
    }
}
