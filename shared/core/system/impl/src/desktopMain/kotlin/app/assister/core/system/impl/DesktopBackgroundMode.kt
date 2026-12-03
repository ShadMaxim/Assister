package app.assister.core.system.impl

import app.assister.core.system.BackgroundMode
import app.assister.core.system.BackgroundModeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class DesktopBackgroundMode(private val preferences: DesktopSystemPreferences) : BackgroundMode {
    private val mutableState = MutableStateFlow(BackgroundModeState(enabled = preferences.backgroundModeEnabled()))
    override val state: StateFlow<BackgroundModeState> = mutableState.asStateFlow()

    override fun setEnabled(enabled: Boolean) {
        preferences.setBackgroundModeEnabled(enabled)
        mutableState.update { it.copy(enabled = enabled) }
    }

    override fun reportIconUnavailable() {
        mutableState.update { it.copy(iconAvailable = false) }
    }
}
