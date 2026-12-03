package app.assister.desktop

import java.nio.charset.StandardCharsets

internal class WindowsLoginItemService(
    private val execute: (List<String>) -> Pair<Int, String> = ::runCommand,
    private val executable: String = ProcessHandle.current().info().command().orElse("Assister.exe"),
) : LoginItemService {
    override fun status(): LoginItemState {
        val result = execute(listOf("reg", "query", RUN_KEY, "/v", VALUE_NAME))
        return if (result.first == 0 && result.second.contains(executable, ignoreCase = true)) LoginItemState.Enabled else LoginItemState.Disabled
    }

    override fun setEnabled(enabled: Boolean): LoginItemState {
        if (enabled) {
            val result = execute(listOf("reg", "add", RUN_KEY, "/v", VALUE_NAME, "/t", "REG_SZ", "/d", executable, "/f"))
            return if (result.first == 0) LoginItemState.Enabled else LoginItemState.Failed(result.second.ifBlank { "Не удалось включить автозапуск" })
        }
        val result = execute(listOf("reg", "delete", RUN_KEY, "/v", VALUE_NAME, "/f"))
        return if (result.first == 0 || result.second.contains("unable to find", ignoreCase = true)) LoginItemState.Disabled
        else LoginItemState.Failed(result.second.ifBlank { "Не удалось выключить автозапуск" })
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
