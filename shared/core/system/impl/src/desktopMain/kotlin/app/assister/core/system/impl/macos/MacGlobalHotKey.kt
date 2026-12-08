package app.assister.core.system.impl.macos

import app.assister.core.system.GlobalHotKey
import app.assister.core.system.GlobalHotKeyEvent
import app.assister.core.system.GlobalHotKeyState
import app.assister.core.system.impl.DesktopSystemPreferences
import app.assister.core.system.impl.JavaDesktopSystemPreferences
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Изолирует Carbon в небольшом native-помощнике: Compose не зависит от JNA и не загружает
 * устаревшие Carbon-заголовки в JVM. Помощник завершается вместе с приложением и тем самым
 * всегда освобождает эксклюзивную регистрацию.
 */
internal class MacGlobalHotKey(
    private val preferences: DesktopSystemPreferences = JavaDesktopSystemPreferences(),
    private val launcher: (Boolean) -> HelperProcess = ::launchBundledHotKeyHelper,
) : GlobalHotKey {
    @Volatile override var enabled = preferences.hotKeyEnabled()
        private set
    private val mutableState = MutableStateFlow<GlobalHotKeyState>(if (enabled) GlobalHotKeyState.Stopped else GlobalHotKeyState.Disabled)
    override val state: StateFlow<GlobalHotKeyState> = mutableState.asStateFlow()

    // Канал держит события, пока интерфейс не начал их собирать: нажатие сразу после запуска не теряется.
    private val eventChannel = Channel<GlobalHotKeyEvent>(Channel.BUFFERED)
    override val events: Flow<GlobalHotKeyEvent> = eventChannel.receiveAsFlow()

    @Volatile private var process: HelperProcess? = null
    private var reader: Thread? = null

    @Synchronized override fun start() {
        if (process != null) return
        mutableState.value = if (enabled) GlobalHotKeyState.Starting else GlobalHotKeyState.Disabled
        try {
            val started = launcher(enabled)
            process = started
            reader = Thread({ readMessages(started) }, "assister-global-hotkey").apply {
                isDaemon = true
                start()
            }
        } catch (error: Exception) {
            mutableState.value = GlobalHotKeyState.Failed(error.message ?: "Не удалось запустить помощник сочетания")
        }
    }

    private fun readMessages(started: HelperProcess) {
        started.process.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                when (val message = parseHotKeyMessage(line)) {
                    HotKeyMessage.Registered -> if (enabled) mutableState.value = GlobalHotKeyState.Registered
                    HotKeyMessage.Conflict -> if (enabled) mutableState.value = GlobalHotKeyState.Conflict
                    HotKeyMessage.Disabled -> if (!enabled) mutableState.value = GlobalHotKeyState.Disabled
                    is HotKeyMessage.Event -> if (enabled) eventChannel.trySend(GlobalHotKeyEvent.QuickAdd(message.processId))
                    is HotKeyMessage.Menu -> eventChannel.trySend(GlobalHotKeyEvent.MenuBarClicked(message.x, message.y))
                    is HotKeyMessage.Failed -> mutableState.value = GlobalHotKeyState.Failed(message.message)
                    null -> Unit
                }
            }
        }
        if (process === started && mutableState.value is GlobalHotKeyState.Starting) {
            mutableState.value = GlobalHotKeyState.Failed("Помощник сочетания завершился до регистрации")
        }
    }

    @Synchronized override fun stop() {
        val active = process ?: return
        process = null
        active.close()
        reader?.join(500)
        reader = null
        mutableState.value = if (enabled) GlobalHotKeyState.Stopped else GlobalHotKeyState.Disabled
    }

    @Synchronized override fun setEnabled(enabled: Boolean) {
        if (this.enabled == enabled) return
        preferences.setHotKeyEnabled(enabled)
        this.enabled = enabled
        val helper = process
        mutableState.value = if (!enabled) GlobalHotKeyState.Disabled else if (helper != null) GlobalHotKeyState.Starting else GlobalHotKeyState.Stopped
        if (helper != null) {
            try {
                helper.process.outputStream.write(if (enabled) "hotkey=on\n".toByteArray() else "hotkey=off\n".toByteArray())
                helper.process.outputStream.flush()
            } catch (error: Exception) {
                mutableState.value = GlobalHotKeyState.Failed(error.message ?: "Не удалось изменить сочетание")
            }
        }
    }

    /** Возвращает фокус приложению, активному непосредственно перед ⌥⌘N. */
    @Synchronized override fun restoreFocus(sourceProcessId: Int?) {
        val active = sourceProcessId ?: return
        val helper = process ?: return
        runCatching {
            helper.process.outputStream.write("restore=$active\n".toByteArray(Charsets.UTF_8))
            helper.process.outputStream.flush()
        }
    }
}

internal sealed interface HotKeyMessage {
    data object Registered : HotKeyMessage
    data object Disabled : HotKeyMessage
    data object Conflict : HotKeyMessage
    data class Event(val processId: Int?) : HotKeyMessage
    data class Menu(val x: Int, val y: Int) : HotKeyMessage
    data class Failed(val message: String) : HotKeyMessage
}

internal fun parseHotKeyMessage(line: String): HotKeyMessage? = when {
    line == "registered" -> HotKeyMessage.Registered
    line == "disabled" -> HotKeyMessage.Disabled
    line.startsWith("conflict=") -> HotKeyMessage.Conflict
    line == "event" -> HotKeyMessage.Event(null)
    line.startsWith("event=") -> HotKeyMessage.Event(line.removePrefix("event=").toIntOrNull()?.takeIf { it > 0 })
    line.startsWith("menu=") -> line.removePrefix("menu=").split(',', limit = 2).let { values ->
        val x = values.getOrNull(0)?.toIntOrNull()
        val y = values.getOrNull(1)?.toIntOrNull()
        if (x != null && y != null) HotKeyMessage.Menu(x, y) else null
    }
    line.startsWith("error=") -> HotKeyMessage.Failed(line.removePrefix("error="))
    else -> null
}

internal class HelperProcess(val process: Process, private val cleanup: () -> Unit = {}) : AutoCloseable {
    override fun close() {
        process.destroy()
        if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly()
        process.inputStream.close()
        process.outputStream.close()
        process.errorStream.close()
        cleanup()
    }
}

private fun launchBundledHotKeyHelper(enabled: Boolean): HelperProcess {
    val directory = Files.createTempDirectory("assister-hotkey-")
    val executable = directory.resolve("hotkey-helper")
    try {
        checkNotNull(MacGlobalHotKey::class.java.getResourceAsStream("/assister/hotkey/hotkey-helper")) {
            "Помощник глобального сочетания не включён в сборку"
        }.use { Files.copy(it, executable) }
        check(executable.toFile().setExecutable(true, true)) { "Не удалось запустить помощник глобального сочетания" }
        return HelperProcess(ProcessBuilder(listOf(executable.toString()) + if (enabled) emptyList() else listOf("--hotkey-disabled")).redirectError(ProcessBuilder.Redirect.DISCARD).start()) {
            Files.deleteIfExists(executable)
            Files.deleteIfExists(directory)
        }
    } catch (error: Exception) {
        Files.deleteIfExists(executable)
        Files.deleteIfExists(directory)
        throw error
    }
}
