package app.assister.desktop

import java.nio.file.Path

/** Реальное состояние Login Item, возвращаемое ServiceManagement. */
internal sealed interface LoginItemState {
    data object Enabled : LoginItemState
    data object Disabled : LoginItemState
    data object RequiresApproval : LoginItemState
    data object Unavailable : LoginItemState
    data class Failed(val message: String) : LoginItemState
}

internal fun LoginItemState.asSettingsLabel(): String = when (this) {
    LoginItemState.Enabled -> "включён"
    LoginItemState.Disabled -> "выключен"
    LoginItemState.RequiresApproval -> "требует подтверждения системы"
    LoginItemState.Unavailable -> "недоступен в этом пакете"
    is LoginItemState.Failed -> "ошибка: $message"
}

/** Управляет запуском Assister при входе через SMAppService внутри установленного .app. */
internal interface LoginItemService {
    fun status(): LoginItemState
    fun setEnabled(enabled: Boolean): LoginItemState
}

internal class MacLoginItemService(
    private val execute: (Boolean?) -> List<String> = ::runLoginItemBridge,
) : LoginItemService {
    override fun status(): LoginItemState = execute(null).toLoginItemState()

    override fun setEnabled(enabled: Boolean): LoginItemState =
        execute(enabled).toLoginItemState()
}

/**
 * Сохраняет выбор только после того, как система приняла его. При необходимости подтверждения
 * сохраняем включённый выбор: настройкам остаётся показать понятный следующий шаг.
 */
internal class LoginItemPreferenceController(
    private val preferences: DesktopAppPreferences,
    private val service: LoginItemService,
) {
    fun status(): LoginItemState = service.status()

    fun setEnabled(enabled: Boolean): LoginItemState {
        val result = service.setEnabled(enabled)
        if ((enabled && (result == LoginItemState.Enabled || result == LoginItemState.RequiresApproval)) ||
            (!enabled && result == LoginItemState.Disabled)
        ) {
            preferences.setLaunchAtLoginEnabled(enabled)
        }
        return result
    }
}

internal fun parseLoginItemState(line: String): LoginItemState? = when (line) {
    "status=enabled" -> LoginItemState.Enabled
    "status=disabled" -> LoginItemState.Disabled
    "status=requires_approval" -> LoginItemState.RequiresApproval
    "status=unavailable" -> LoginItemState.Unavailable
    else -> line.removePrefix("error=").takeIf { line.startsWith("error=") }?.let(LoginItemState::Failed)
}

private fun List<String>.toLoginItemState(): LoginItemState =
    asReversed().firstNotNullOfOrNull(::parseLoginItemState)
        ?: LoginItemState.Failed("Помощник автозапуска не вернул состояние")

internal fun loginItemHelperPath(applicationCommand: String?): Path? {
    val launcher = applicationCommand?.let { runCatching { Path.of(it) }.getOrNull() } ?: return null
    val macOsDirectory = launcher.parent ?: return null
    val contentsDirectory = macOsDirectory.parent ?: return null
    if (macOsDirectory.fileName.toString() != "MacOS" || contentsDirectory.fileName.toString() != "Contents") return null
    return macOsDirectory.resolve("liblogin-item-bridge.dylib")
}

private fun runLoginItemBridge(enabled: Boolean?): List<String> {
    check(System.getProperty("os.name").startsWith("Mac")) { "Автозапуск доступен только на macOS" }
    // Запуск из Gradle или IDE идёт вне пакета .app: автозапуск там недоступен, но приложение должно открыться.
    val library = loginItemHelperPath(ProcessHandle.current().info().command().orElse(null)) ?: return listOf("status=unavailable")
    check(library.toFile().isFile) { "Мост автозапуска не включён в пакет Assister.app" }
    MacLoginItemNativeBridge.load(library)
    return (if (enabled == null) MacLoginItemNativeBridge.nativeStatus() else MacLoginItemNativeBridge.nativeSetEnabled(enabled)).lines()
}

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
