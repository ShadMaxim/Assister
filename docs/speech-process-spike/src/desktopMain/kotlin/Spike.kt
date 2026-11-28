import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private class Helper(path: String) : AutoCloseable {
    private val process = ProcessBuilder(path).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    private val input = process.outputStream.bufferedWriter(Charsets.UTF_8)
    private val output = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8))
    private val reader = Executors.newSingleThreadExecutor()

    fun request(command: String): String {
        input.write(command)
        input.newLine()
        input.flush()
        val pending = reader.submit<String?> { output.readLine() }
        return requireNotNull(pending.get(5, TimeUnit.SECONDS)) { "Процесс завершился без ответа" }
    }

    override fun close() {
        process.destroy()
        if (!process.waitFor(5, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            check(process.waitFor(5, TimeUnit.SECONDS)) { "Процесс не завершился" }
        }
        check(!process.isAlive)
        input.close()
        output.close()
        reader.shutdownNow()
        check(reader.awaitTermination(5, TimeUnit.SECONDS))
    }
}

fun main(args: Array<String>) {
    val helperPath = args.single()
    repeat(2) {
        Helper(helperPath).use { helper ->
            check(helper.request("success") == "{\"status\":\"success\",\"text\":\"Тестовая фраза\"}")
            check(helper.request("error") == "{\"message\":\"Распознавание недоступно\",\"status\":\"error\"}")
            check(helper.request("wait") == "{\"status\":\"ready\"}")
        }
    }
    println("T09_OK")
}
