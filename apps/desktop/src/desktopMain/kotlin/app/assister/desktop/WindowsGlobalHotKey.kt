package app.assister.desktop

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser
import java.awt.EventQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Global quick-add shortcut on Windows: Win+Alt+N. */
internal class WindowsGlobalHotKey(private val onQuickAdd: () -> Unit) : AutoCloseable {
    private val mutableState = MutableStateFlow<GlobalHotKeyState>(GlobalHotKeyState.Stopped)
    val state: StateFlow<GlobalHotKeyState> = mutableState.asStateFlow()
    private val stopped = AtomicBoolean(false)
    private var thread: Thread? = null
    @Volatile private var threadId: Int = 0

    fun start() {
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
                if (message.message == WinUser.WM_HOTKEY && message.wParam.toInt() == HOTKEY_ID) EventQueue.invokeLater(onQuickAdd)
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

    override fun close() {
        if (!stopped.compareAndSet(false, true)) return
        val active = thread ?: return
        User32.INSTANCE.PostThreadMessage(threadId, WinUser.WM_QUIT, null, null)
        active.join(1000)
        thread = null
    }

    private companion object {
        const val HOTKEY_ID = 0xA551
        const val VK_N = 0x4E
    }
}

internal fun desktopQuickAddShortcut(osName: String): String =
    if (osName.startsWith("Windows", ignoreCase = true)) "Win+Alt+N" else "⌥⌘N"
