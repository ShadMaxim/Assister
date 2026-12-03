package app.assister.core.system

import kotlinx.coroutines.flow.StateFlow

/** Работа после закрытия окна: окно скрывается, значок остаётся в строке меню или трее. */
interface BackgroundMode {
    val state: StateFlow<BackgroundModeState>

    fun setEnabled(enabled: Boolean)

    /** Приложение не смогло показать значок: без него закрытие окна завершает работу. */
    fun reportIconUnavailable()
}

data class BackgroundModeState(
    val enabled: Boolean,
    val supported: Boolean = true,
    val iconAvailable: Boolean = true,
) {
    /** Скрывать окно при закрытии можно, только когда к приложению можно вернуться через значок. */
    val hidesWindowOnClose: Boolean get() = supported && enabled && iconAvailable
}
