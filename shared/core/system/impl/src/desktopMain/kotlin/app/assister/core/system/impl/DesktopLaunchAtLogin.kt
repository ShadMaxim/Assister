package app.assister.core.system.impl

import app.assister.core.system.LaunchAtLogin
import app.assister.core.system.LaunchAtLoginState
import app.assister.core.system.LoginItemStatus
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Сохраняет выбор только после того, как система его приняла. Если система требует подтверждения,
 * включённый выбор сохраняется: настройкам остаётся показать следующий шаг.
 */
internal class DesktopLaunchAtLogin(
    private val preferences: DesktopSystemPreferences,
    private val service: LoginItemService,
    private val io: CoroutineDispatcher,
) : LaunchAtLogin {
    private val mutableState = MutableStateFlow(
        LaunchAtLoginState(enabled = preferences.launchAtLoginEnabled(), status = LoginItemStatus.Checking),
    )
    override val state: StateFlow<LaunchAtLoginState> = mutableState.asStateFlow()

    override suspend fun refresh() {
        val status = call { service.status() }
        mutableState.update { it.copy(status = status) }
    }

    override suspend fun setEnabled(enabled: Boolean) {
        val result = call { service.setEnabled(enabled) }
        val accepted = if (enabled) {
            result == LoginItemStatus.Enabled || result == LoginItemStatus.RequiresApproval
        } else {
            result == LoginItemStatus.Disabled
        }
        if (accepted) preferences.setLaunchAtLoginEnabled(enabled)
        mutableState.value = LaunchAtLoginState(enabled = preferences.launchAtLoginEnabled(), status = result)
    }

    private suspend fun call(block: () -> LoginItemStatus): LoginItemStatus = try {
        withContext(io) { block() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        LoginItemStatus.Failed(e.message ?: "Не удалось обратиться к системе")
    }
}
