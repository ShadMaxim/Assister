package app.assister.settings.impl

import app.assister.core.system.BackgroundMode
import app.assister.core.system.BackgroundModeState
import app.assister.core.system.GlobalHotKey
import app.assister.core.system.GlobalHotKeyState
import app.assister.core.system.LaunchAtLogin
import app.assister.core.system.LaunchAtLoginState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Запуск при входе, фоновый режим и глобальное сочетание для экрана настроек. */
@Inject
class SystemIntegrationUseCase(
    private val launchAtLogin: LaunchAtLogin,
    private val backgroundMode: BackgroundMode,
    private val globalHotKey: GlobalHotKey,
) {
    fun observe(): Flow<SystemIntegrationState> =
        combine(launchAtLogin.state, backgroundMode.state, globalHotKey.state) { login, background, hotKey ->
            SystemIntegrationState(login, background, hotKey, globalHotKey.enabled)
        }

    suspend fun refreshLaunchAtLogin() = launchAtLogin.refresh()

    suspend fun setLaunchAtLogin(enabled: Boolean) = launchAtLogin.setEnabled(enabled)

    fun setBackgroundMode(enabled: Boolean) = backgroundMode.setEnabled(enabled)

    fun setHotKeyEnabled(enabled: Boolean) = globalHotKey.setEnabled(enabled)
}

data class SystemIntegrationState(
    val launchAtLogin: LaunchAtLoginState,
    val backgroundMode: BackgroundModeState,
    val hotKey: GlobalHotKeyState,
    val hotKeyEnabled: Boolean = true,
)
