package app.assister.core.system.impl.windows

import app.assister.core.system.GlobalHotKey
import app.assister.core.system.GlobalHotKeyEvent
import app.assister.core.system.GlobalHotKeyState
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/** «Быстро добавить» на Windows: Win+Alt+N через `RegisterHotKey`. Повторный запуск после [stop] не поддерживается. */
internal class WindowsGlobalHotKey : GlobalHotKey {
    private val mutableState = MutableStateFlow<GlobalHotKeyState>(GlobalHotKeyState.Stopped)
    override val state: StateFlow<GlobalHotKeyState> = mutableState.asStateFlow()
    private val eventChannel = Channel<GlobalHotKeyEvent>(Channel.BUFFERED)
    override val events: Flow<GlobalHotKeyEvent> = eventChannel.receiveAsFlow()
    private val stopped = AtomicBoolean(false)
    private var thread: Thread? = null
    @Volatile private var threadId: Int = 0

    override fun start() {
        if (thread != null) return
        mutableState.value = GlobalHotKeyState.Starting
        thread = Thread(::messageLoop, "assister-windows-hotkey").apply { isDaemon = true; start() }
    }

    private fun messageLoop() {
        threadId = Kernel32.INSTANCE.GetCurrentThreadId()
        if (!User32.INSTANCE.RegisterHotKey(null, HOTKEY_ID, WinUser.MOD_WIN or WinUser.MOD_ALT, VK_N)) {
            mutableState.value = GlobalHotKeyState.Conflict
            return
        }
        mutableState.value = GlobalHotKeyState.Registered
        try {
            val message = WinUser.MSG()
            while (!stopped.get() && User32.INSTANCE.GetMessage(message, null, 0, 0) > 0) {
                if (message.message == WinUser.WM_HOTKEY && message.wParam.toInt() == HOTKEY_ID) eventChannel.trySend(GlobalHotKeyEvent.QuickAdd(sourceProcessId = null))
                User32.INSTANCE.TranslateMessage(message)
                User32.INSTANCE.DispatchMessage(message)
            }
        } catch (error: Throwable) {
            mutableState.value = GlobalHotKeyState.Failed(error.message ?: "Ошибка обработки сочетания")
        } finally {
            User32.INSTANCE.UnregisterHotKey(null, HOTKEY_ID)
            mutableState.value = GlobalHotKeyState.Stopped
        }
    }

    override fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        val active = thread ?: return
        User32.INSTANCE.PostThreadMessage(threadId, WinUser.WM_QUIT, null, null)
        active.join(1000)
        thread = null
    }

    /** Windows сама возвращает фокус после закрытия окна быстрого ввода. */
    override fun restoreFocus(sourceProcessId: Int?) = Unit

    private companion object {
        const val HOTKEY_ID = 0xA551
        const val VK_N = 0x4E
    }
}

