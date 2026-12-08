package app.assister.core.system.impl

import app.assister.core.system.BackgroundMode
import app.assister.core.system.BackgroundModeState
import app.assister.core.system.GlobalHotKey
import app.assister.core.system.GlobalHotKeyEvent
import app.assister.core.system.GlobalHotKeyState
import app.assister.core.system.LaunchAtLogin
import app.assister.core.system.LaunchAtLoginState
import app.assister.core.system.LoginItemStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Платформы без запуска при входе, фонового значка и глобального сочетания: Android и Linux. */
internal object UnsupportedLaunchAtLogin : LaunchAtLogin {
    override val state: StateFlow<LaunchAtLoginState> =
        MutableStateFlow(LaunchAtLoginState(enabled = false, status = LoginItemStatus.Unsupported)).asStateFlow()

    override suspend fun refresh() = Unit

    override suspend fun setEnabled(enabled: Boolean) = Unit
}

internal object UnsupportedBackgroundMode : BackgroundMode {
    override val state: StateFlow<BackgroundModeState> =
        MutableStateFlow(BackgroundModeState(enabled = false, supported = false)).asStateFlow()

    override fun setEnabled(enabled: Boolean) = Unit

    override fun reportIconUnavailable() = Unit
}

internal object UnsupportedGlobalHotKey : GlobalHotKey {
    override val enabled: Boolean = false
    override val state: StateFlow<GlobalHotKeyState> = MutableStateFlow(GlobalHotKeyState.Unsupported).asStateFlow()
    override val events: Flow<GlobalHotKeyEvent> = emptyFlow()

    override fun start() = Unit

    override fun stop() = Unit

    override fun setEnabled(enabled: Boolean) = Unit

    override fun restoreFocus(sourceProcessId: Int?) = Unit
}
