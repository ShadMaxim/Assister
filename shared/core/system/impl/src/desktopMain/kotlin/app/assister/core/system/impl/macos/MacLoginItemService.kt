package app.assister.core.system.impl.macos

import app.assister.core.system.LoginItemStatus
import app.assister.core.system.impl.LoginItemService
import java.nio.file.Path

/**
 * Управляет запуском Assister при входе через SMAppService. JNI-мост `liblogin-item-bridge.dylib`
 * лежит в `Assister.app/Contents/MacOS` и выполняется в процессе приложения, поэтому система
 * видит пакет Assister. Исходник моста — `native/macos/LoginItemBridge.m` этого модуля.
 */
internal class MacLoginItemService(
    private val execute: (Boolean?) -> List<String> = ::runLoginItemBridge,
) : LoginItemService {
    override fun status(): LoginItemStatus = execute(null).toLoginItemStatus()

    override fun setEnabled(enabled: Boolean): LoginItemStatus = execute(enabled).toLoginItemStatus()
}

/** Ручная проверка моста из командной строки: `-Dassister.loginItemCommand=status|enable|disable`. */
fun runMacLoginItemCommand(command: String): String {
    val service = MacLoginItemService()
    val status = when (command) {
        "status" -> service.status()
        "enable" -> service.setEnabled(true)
        "disable" -> service.setEnabled(false)
        else -> LoginItemStatus.Failed("Неизвестная команда автозапуска: $command")
    }
    return status.toString()
}

internal fun parseLoginItemStatus(line: String): LoginItemStatus? = when (line) {
    "status=enabled" -> LoginItemStatus.Enabled
    "status=disabled" -> LoginItemStatus.Disabled
    "status=requires_approval" -> LoginItemStatus.RequiresApproval
    "status=unavailable" -> LoginItemStatus.Unavailable
    else -> line.removePrefix("error=").takeIf { line.startsWith("error=") }?.let(LoginItemStatus::Failed)
}

private fun List<String>.toLoginItemStatus(): LoginItemStatus =
    asReversed().firstNotNullOfOrNull(::parseLoginItemStatus)
        ?: LoginItemStatus.Failed("Помощник автозапуска не вернул состояние")

internal fun loginItemHelperPath(applicationCommand: String?): Path? {
    val launcher = applicationCommand?.let { runCatching { Path.of(it) }.getOrNull() } ?: return null
    val macOsDirectory = launcher.parent ?: return null
    val contentsDirectory = macOsDirectory.parent ?: return null
    if (macOsDirectory.fileName.toString() != "MacOS" || contentsDirectory.fileName.toString() != "Contents") return null
    return macOsDirectory.resolve("liblogin-item-bridge.dylib")
}

private fun runLoginItemBridge(enabled: Boolean?): List<String> {
    // Запуск из Gradle или IDE идёт вне пакета .app: автозапуск там недоступен, но приложение должно открыться.
    val library = loginItemHelperPath(ProcessHandle.current().info().command().orElse(null)) ?: return listOf("status=unavailable")
    check(library.toFile().isFile) { "Мост автозапуска не включён в пакет Assister.app" }
    MacLoginItemNativeBridge.load(library)
    return (if (enabled == null) MacLoginItemNativeBridge.nativeStatus() else MacLoginItemNativeBridge.nativeSetEnabled(enabled)).lines()
}

/** Имя класса зашито в `JNI_OnLoad` моста: при переносе класса обнови `FindClass` в LoginItemBridge.m. */
internal object MacLoginItemNativeBridge {
    private var loaded = false

    fun load(path: Path) {
        if (!loaded) {
            System.load(path.toAbsolutePath().toString())
            loaded = true
        }
    }

    @JvmStatic external fun nativeStatus(): String
    @JvmStatic external fun nativeSetEnabled(enabled: Boolean): String
}
