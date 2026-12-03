package app.assister.core.system.impl.windows

import app.assister.core.system.LoginItemStatus
import app.assister.core.system.impl.LoginItemService
import java.nio.charset.StandardCharsets

/** Запуск при входе через ключ `Run` реестра текущего пользователя. */
internal class WindowsLoginItemService(
    private val execute: (List<String>) -> Pair<Int, String> = ::runCommand,
    private val executable: String = ProcessHandle.current().info().command().orElse("Assister.exe"),
) : LoginItemService {
    override fun status(): LoginItemStatus {
        val result = execute(listOf("reg", "query", RUN_KEY, "/v", VALUE_NAME))
        return if (result.first == 0 && result.second.contains(executable, ignoreCase = true)) LoginItemStatus.Enabled else LoginItemStatus.Disabled
    }

    override fun setEnabled(enabled: Boolean): LoginItemStatus {
        if (enabled) {
            val result = execute(listOf("reg", "add", RUN_KEY, "/v", VALUE_NAME, "/t", "REG_SZ", "/d", executable, "/f"))
            return if (result.first == 0) LoginItemStatus.Enabled else LoginItemStatus.Failed(result.second.ifBlank { "Не удалось включить автозапуск" })
        }
        val result = execute(listOf("reg", "delete", RUN_KEY, "/v", VALUE_NAME, "/f"))
        return if (result.first == 0 || result.second.contains("unable to find", ignoreCase = true)) LoginItemStatus.Disabled
        else LoginItemStatus.Failed(result.second.ifBlank { "Не удалось выключить автозапуск" })
    }

    companion object {
        private const val RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"
        private const val VALUE_NAME = "Assister"

        private fun runCommand(arguments: List<String>): Pair<Int, String> {
            val process = ProcessBuilder(arguments).redirectErrorStream(true).start()
            val output = process.inputStream.readBytes().toString(StandardCharsets.UTF_8)
            return process.waitFor() to output
        }
    }
}
