package app.assister.core.system

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Системное сочетание «Быстро добавить», которое работает, когда Assister в фоне. */
interface GlobalHotKey {
    val state: StateFlow<GlobalHotKeyState>
    val enabled: Boolean

    /** События приходят после [start]; собирать их нужно в потоке интерфейса. */
    val events: Flow<GlobalHotKeyEvent>

    fun start()

    fun stop()

    /** Сохраняет настройку и регистрирует или освобождает сочетание. */
    fun setEnabled(enabled: Boolean)

    /** Возвращает фокус приложению, активному перед сочетанием, если система это позволяет. */
    fun restoreFocus(sourceProcessId: Int?)
}

sealed interface GlobalHotKeyState {
    data object Starting : GlobalHotKeyState
    data object Registered : GlobalHotKeyState
    data object Conflict : GlobalHotKeyState
    data class Failed(val message: String) : GlobalHotKeyState
    data object Disabled : GlobalHotKeyState
    data object Stopped : GlobalHotKeyState
    data object Unsupported : GlobalHotKeyState
}

sealed interface GlobalHotKeyEvent {
    /** [sourceProcessId] — приложение, активное в момент нажатия, если система его сообщила. */
    data class QuickAdd(val sourceProcessId: Int?) : GlobalHotKeyEvent

    /** Щелчок по значку в строке меню macOS: его обслуживает тот же помощник, что и сочетание. */
    data class MenuBarClicked(val x: Int, val y: Int) : GlobalHotKeyEvent
}
