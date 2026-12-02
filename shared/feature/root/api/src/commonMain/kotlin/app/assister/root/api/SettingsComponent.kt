package app.assister.root.api

import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

data class SettingsState(
    val zone: String = "", val pending: String? = null, val boundary: String = "",
    val appliesFrom: String? = null, val hideCompleted: Boolean = false,
    val zones: List<String> = emptyList(),
    val speechStatus: String = "Проверяем доступность…", val speechDetail: String = "",
    val speechContextEnabled: Boolean? = null, val speechError: String? = null,
    val loading: Boolean = true, val busy: Boolean = false, val error: String? = null,
    val backgroundMode: Boolean = true, val launchAtLogin: Boolean = false,
    val launchStatus: String = "Проверяем…", val hotKeyStatus: String = "Проверяем…",
    val exportBusy: Boolean = false, val exportPath: String? = null, val exportError: String? = null,
)

/** Desktop hooks are supplied by the macOS entry point; common UI remains platform-neutral. */
object DesktopSettingsRuntime {
    var backgroundMode: Boolean = true
    var launchAtLogin: Boolean = false
    var launchStatus: String = "Проверяем…"
    var hotKeyStatus: String = "Проверяем…"
    var onBackgroundModeChanged: (Boolean) -> Unit = { backgroundMode = it }
    var onLaunchAtLoginChanged: (Boolean) -> Unit = { launchAtLogin = it }
}

interface SettingsComponent {
    val uiState: StateFlow<SettingsState>
    fun setZone(value: String)
    fun setHideCompleted(value: Boolean)
    fun setSpeechContextEnabled(value: Boolean)
    fun setBackgroundMode(value: Boolean)
    fun setLaunchAtLogin(value: Boolean)
    fun exportProfile() = Unit
    fun retry()
    fun interface Factory { operator fun invoke(context: ComponentContext): SettingsComponent }
}
