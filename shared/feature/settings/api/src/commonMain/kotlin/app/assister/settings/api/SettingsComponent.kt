package app.assister.settings.api

import app.assister.core.render.Renderer
import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

data class SettingsState(
    val zone: String = "", val pending: String? = null, val boundary: String = "",
    val appliesFrom: String? = null, val hideCompleted: Boolean = false,
    val weeklyTarget: Int? = null,
    val zones: List<String> = emptyList(),
    val speechStatus: String = "Проверяем доступность…", val speechDetail: String = "",
    val speechContextEnabled: Boolean? = null, val speechError: String? = null,
    val loading: Boolean = true, val busy: Boolean = false, val error: String? = null,
    val backgroundMode: Boolean = true,
    val backgroundModeDetail: String = "Фоновый режим скрывает окно и оставляет значок Ritm.",
    val hotKeyEnabled: Boolean = true,
    val launchAtLogin: Boolean = false,
    val launchStatus: String = "Проверяем…", val hotKeyStatus: String = "Проверяем…",
    val accountEmail: String? = null, val accountBusy: Boolean = false, val accountError: String? = null,
    val exportBusy: Boolean = false, val exportPath: String? = null, val exportError: String? = null,
)

interface SettingsComponent {
    val uiState: StateFlow<SettingsState>
    fun setZone(value: String)
    fun setHideCompleted(value: Boolean)
    fun setWeeklyTarget(value: Int?)
    fun setSpeechContextEnabled(value: Boolean)
    fun setHotKeyEnabled(value: Boolean)
    fun setBackgroundMode(value: Boolean)
    fun setLaunchAtLogin(value: Boolean)
    fun exportProfile() = Unit
    fun signIn(email: String, password: String) = Unit
    fun signOut() = Unit
    fun retry()
    fun interface Factory { operator fun invoke(context: ComponentContext): SettingsComponent }
}

/** Настройки. */
interface SettingsUi : Renderer<SettingsComponent>

val LocalSyncSection = androidx.compose.runtime.staticCompositionLocalOf<(@androidx.compose.runtime.Composable () -> Unit)?> { null }
