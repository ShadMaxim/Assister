package app.assister.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Состояние регистрации ⌥⌘N, которое подключается к экрану настроек, когда он появится. */
internal sealed interface GlobalHotKeyState {
    data object Starting : GlobalHotKeyState
    data object Registered : GlobalHotKeyState
    data object Conflict : GlobalHotKeyState
    data class Failed(val message: String) : GlobalHotKeyState
    data object Stopped : GlobalHotKeyState
}

internal fun GlobalHotKeyState.asSettingsLabel(): String = when (this) {
    GlobalHotKeyState.Starting -> "проверяется"
    GlobalHotKeyState.Registered -> "зарегистрировано"
    GlobalHotKeyState.Conflict -> "занято другим приложением"
    is GlobalHotKeyState.Failed -> "ошибка: $message"
    GlobalHotKeyState.Stopped -> "не зарегистрировано"
}

/**
 * Изолирует Carbon в небольшом native-помощнике: Compose не зависит от JNA и не загружает
 * устаревшие Carbon-заголовки в JVM. Помощник завершается вместе с приложением и тем самым
 * всегда освобождает эксклюзивную регистрацию.
 */
internal class MacGlobalHotKey(
    private val onQuickAdd: (Int?) -> Unit,
    private val onMenuBarClick: (MenuBarClick) -> Unit = {},
    private val launcher: () -> HelperProcess = ::launchBundledHotKeyHelper,
) : AutoCloseable {
    private val mutableState = MutableStateFlow<GlobalHotKeyState>(GlobalHotKeyState.Stopped)
    val state: StateFlow<GlobalHotKeyState> = mutableState.asStateFlow()

    private var process: HelperProcess? = null
    private var reader: Thread? = null

    fun start() {
        if (process != null) return
        mutableState.value = GlobalHotKeyState.Starting
        try {
            val started = launcher()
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
                    HotKeyMessage.Registered -> mutableState.value = GlobalHotKeyState.Registered
                    HotKeyMessage.Conflict -> mutableState.value = GlobalHotKeyState.Conflict
                    is HotKeyMessage.Event -> SwingUtilities.invokeLater { onQuickAdd(message.processId) }
                    is HotKeyMessage.Menu -> SwingUtilities.invokeLater { onMenuBarClick(MenuBarClick(message.x, message.y)) }
                    is HotKeyMessage.Failed -> mutableState.value = GlobalHotKeyState.Failed(message.message)
                    null -> Unit
                }
            }
        }
        if (process === started && mutableState.value is GlobalHotKeyState.Starting) {
            mutableState.value = GlobalHotKeyState.Failed("Помощник сочетания завершился до регистрации")
        }
    }

    override fun close() {
        val active = process ?: return
        process = null
        active.close()
        reader?.join(500)
        reader = null
        mutableState.value = GlobalHotKeyState.Stopped
    }

    /** Возвращает фокус приложению, активному непосредственно перед ⌥⌘N. */
    fun restoreFocus(processId: Int?) {
        val active = processId ?: return
        val helper = process ?: return
        runCatching {
            helper.process.outputStream.write("restore=$active\n".toByteArray(Charsets.UTF_8))
            helper.process.outputStream.flush()
        }
    }
}

internal sealed interface HotKeyMessage {
    data object Registered : HotKeyMessage
    data object Conflict : HotKeyMessage
    data class Event(val processId: Int?) : HotKeyMessage
    data class Menu(val x: Int, val y: Int) : HotKeyMessage
    data class Failed(val message: String) : HotKeyMessage
}

internal fun parseHotKeyMessage(line: String): HotKeyMessage? = when {
    line == "registered" -> HotKeyMessage.Registered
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

internal data class MenuBarClick(val x: Int, val y: Int)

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

private fun launchBundledHotKeyHelper(): HelperProcess {
    check(System.getProperty("os.name").startsWith("Mac")) { "Глобальное сочетание доступно только на macOS" }
    val directory = Files.createTempDirectory("assister-hotkey-")
    val executable = directory.resolve("hotkey-helper")
    try {
        checkNotNull(MacGlobalHotKey::class.java.getResourceAsStream("/assister/hotkey/hotkey-helper")) {
            "Помощник глобального сочетания не включён в сборку"
        }.use { Files.copy(it, executable) }
        check(executable.toFile().setExecutable(true, true)) { "Не удалось запустить помощник глобального сочетания" }
        return HelperProcess(ProcessBuilder(executable.toString()).redirectError(ProcessBuilder.Redirect.DISCARD).start()) {
            Files.deleteIfExists(executable)
            Files.deleteIfExists(directory)
        }
    } catch (error: Exception) {
        Files.deleteIfExists(executable)
        Files.deleteIfExists(directory)
        throw error
    }
}
