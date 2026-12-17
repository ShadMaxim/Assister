package app.assister.settings.api

import app.assister.core.auth.RecoveryAction
import app.assister.core.auth.AccountStatus
import app.assister.core.render.Renderer
import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

data class LogoutChange(val id: String, val title: String, val action: String)
data class LogoutDialog(
    val changes: List<LogoutChange>,
    val global: Boolean = false,
    val waiting: Boolean = false,
    val error: String? = null,
)

data class DeletionDialog(val ids: Set<String>, val confirm: Boolean = false)

data class SettingsState(
    val deletion: DeletionDialog? = null,
    val accountDeleted: Boolean = false,
    val logout: LogoutDialog? = null,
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
    val workspaceReady: Boolean? = null, val revision: Long? = null,
    val google: app.assister.core.auth.GoogleLogin? = null, val emailCode: app.assister.core.auth.EmailCodeState? = null, val recovery: AccountStatus.Recovery? = null, val confirmationEmail: String? = null, val accountEmail: String? = null, val accountBusy: Boolean = false, val accountError: String? = null,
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
    fun googleLogin(cancel: Boolean) = Unit
    fun verifyEmailCode(email: String, code: String) = Unit
    fun requestEmailCode(email: String) = Unit
    fun recover(action: RecoveryAction) = Unit
    fun register(email: String, password: String) = Unit
    fun signIn(email: String, password: String) = Unit
    fun signOut() = Unit
    fun signOutEverywhere() = Unit
    fun startDeletion() = Unit
    fun confirmDeletion() = Unit
    fun cancelDeletion() = Unit
    fun deleteAccount(password: String) = Unit
    fun cancelLogout() = Unit
    fun waitForSync() = Unit
    fun discardAndSignOut(ids: Set<String>) = Unit
    fun retry()
    fun interface Factory { operator fun invoke(context: ComponentContext): SettingsComponent }
}

/** Настройки. */
interface SettingsUi : Renderer<SettingsComponent>

val LocalSyncSection = androidx.compose.runtime.staticCompositionLocalOf<(@androidx.compose.runtime.Composable () -> Unit)?> { null }
