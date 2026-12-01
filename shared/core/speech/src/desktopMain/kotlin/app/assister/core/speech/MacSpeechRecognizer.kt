package app.assister.core.speech

import app.assister.core.coroutines.AppDispatchers
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Каждый вызов запускает отдельный помощник; аудио передаётся только внутри этого процесса. */
@ContributesBinding(AppScope::class)
@Inject
class MacSpeechRecognizer internal constructor(
    private val dispatchers: AppDispatchers,
) : SpeechRecognizer {
    internal var launchHelper: (List<String>) -> HelperProcess = ::launchBundledHelper

    override suspend fun capabilities(locale: String): SpeechCapabilities = withContext(dispatchers.io) {
        val helper = launchHelper(listOf("capabilities", locale))
        try {
            check(helper.process.waitFor(10, TimeUnit.SECONDS)) { "Превышено время ожидания речевого помощника" }
            check(helper.process.exitValue() == 0) { "Речевой помощник завершился с ошибкой" }
            val response = Json.parseToJsonElement(requireNotNull(helper.process.inputStream.bufferedReader().readLine())).jsonObject
            check(response["type"]?.jsonPrimitive?.content == "capabilities") { "Некорректный ответ речевого помощника" }
            SpeechCapabilities(
                localeSupported = response.getValue("localeSupported").jsonPrimitive.boolean,
                available = response.getValue("available").jsonPrimitive.boolean,
                onDeviceSupported = response.getValue("onDeviceSupported").jsonPrimitive.boolean,
                modelStatus = SpeechModelStatus.SystemManaged,
                microphonePermission = permission(response.getValue("microphonePermission").jsonPrimitive.content),
                speechPermission = permission(response.getValue("speechPermission").jsonPrimitive.content),
            )
        } finally {
            helper.close()
        }
    }

    override suspend fun requestPermissions(): SpeechPermissions = withContext(dispatchers.io) {
        val helper = launchHelper(listOf("request-permissions"))
        try {
            val response = runInterruptible {
                check(helper.process.waitFor(180, TimeUnit.SECONDS)) { "Превышено время ожидания разрешений" }
                check(helper.process.exitValue() == 0) { "Не удалось запросить разрешения" }
                Json.parseToJsonElement(requireNotNull(helper.process.inputStream.bufferedReader().readLine())).jsonObject
            }
            check(response["type"]?.jsonPrimitive?.content == "permissions") { "Некорректный ответ о разрешениях" }
            SpeechPermissions(
                microphone = permission(response.getValue("microphonePermission").jsonPrimitive.content),
                speech = permission(response.getValue("speechPermission").jsonPrimitive.content),
            )
        } finally {
            helper.close()
        }
    }

    override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode): SpeechSession =
        start(scope, locale, mode, emptyList())

    override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode, contextualStrings: List<String>): SpeechSession =
        ProcessSpeechSession(scope, dispatchers, locale, mode, contextualStrings, launchHelper)
}

private fun permission(value: String): SpeechPermission = when (value) {
    "granted" -> SpeechPermission.Granted
    "denied" -> SpeechPermission.Denied
    "undetermined" -> SpeechPermission.Undetermined
    else -> SpeechPermission.Restricted
}

internal class HelperProcess(val process: Process, private val cleanup: () -> Unit = {}) : AutoCloseable {
    override fun close() {
        process.destroy()
        if (!process.waitFor(2, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            process.waitFor(2, TimeUnit.SECONDS)
        }
        process.inputStream.close()
        process.outputStream.close()
        process.errorStream.close()
        cleanup()
    }
}

private fun launchBundledHelper(args: List<String>): HelperProcess {
    check(System.getProperty("os.name").startsWith("Mac")) { "Распознавание речи доступно только на macOS" }
    val directory = Files.createTempDirectory("assister-speech-")
    val app = directory.resolve("AssisterSpeech.app")
    val files = listOf("Contents/Info.plist", "Contents/MacOS/speech-helper", "Contents/_CodeSignature/CodeResources")
    fun cleanup() {
        files.asReversed().forEach { Files.deleteIfExists(app.resolve(it)) }
        Files.deleteIfExists(app.resolve("Contents/_CodeSignature"))
        Files.deleteIfExists(app.resolve("Contents/MacOS"))
        Files.deleteIfExists(app.resolve("Contents"))
        Files.deleteIfExists(app)
        Files.deleteIfExists(directory)
    }
    try {
        files.forEach { name ->
            val resource = "/assister/speech/AssisterSpeech.app/$name"
            val target = app.resolve(name)
            Files.createDirectories(target.parent)
            checkNotNull(MacSpeechRecognizer::class.java.getResourceAsStream(resource)) {
                "Речевой помощник не включён в сборку: $name"
            }.use { Files.copy(it, target) }
        }
        val executable = app.resolve("Contents/MacOS/speech-helper")
        check(executable.toFile().setExecutable(true, true)) { "Не удалось запустить речевой помощник" }
        val process = ProcessBuilder(listOf(executable.toString()) + args)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        return HelperProcess(process, ::cleanup)
    } catch (error: Exception) {
        cleanup()
        throw error
    }
}

@OptIn(InternalCoroutinesApi::class)
internal class ProcessSpeechSession(
    private val scope: CoroutineScope,
    private val dispatchers: AppDispatchers,
    locale: String,
    mode: SpeechMode,
    contextualStrings: List<String>,
    launchHelper: (List<String>) -> HelperProcess,
) : SpeechSession {
    private val lock = Any()
    private val mutableState = MutableStateFlow<SpeechState>(SpeechState.Starting)
    override val state: StateFlow<SpeechState> = mutableState.asStateFlow()
    private var helper: HelperProcess? = null
    private var stopRequested = false
    private var terminal = false
    private var stopTimeout: Job? = null
    private val job: Job = scope.launch(dispatchers.io) {
        try {
            val started = launchHelper(listOf("start", locale, if (mode == SpeechMode.OnDevice) "on-device" else "network") + contextualStrings)
            synchronized(lock) {
                helper = started
                if (terminal) started.process.destroy()
                else if (stopRequested) sendStop(started)
            }
            started.process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    val json = Json.parseToJsonElement(line).jsonObject
                    when (json["type"]?.jsonPrimitive?.content) {
                        "listening" -> synchronized(lock) {
                            if (!terminal && !stopRequested) mutableState.value = SpeechState.Listening
                        }
                        "partial" -> synchronized(lock) {
                            if (!terminal && !stopRequested) mutableState.value = SpeechState.Partial(json.getValue("text").jsonPrimitive.content)
                        }
                        "success" -> { complete(SpeechState.Success(json.getValue("text").jsonPrimitive.content)); break }
                        "error" -> { complete(SpeechState.Error(json.getValue("message").jsonPrimitive.content)); break }
                        else -> { complete(SpeechState.Error("Некорректный ответ речевого помощника")); break }
                    }
                }
            }
            complete(SpeechState.Error("Речевой помощник завершился без результата"))
        } catch (cancelled: CancellationException) {
            complete(SpeechState.Cancelled)
            throw cancelled
        } catch (error: Exception) {
            complete(SpeechState.Error(error.message ?: "Ошибка распознавания речи"))
        } finally {
            synchronized(lock) { helper.also { helper = null } }?.close()
        }
    }

    init {
        job.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
            if (cause != null) cancel()
        }
    }

    override fun stop() = synchronized(lock) {
        if (!terminal && !stopRequested) {
            stopRequested = true
            mutableState.value = SpeechState.Finishing
            stopTimeout = scope.launch(dispatchers.io) {
                delay(15_000)
                synchronized(lock) {
                    if (!terminal) {
                        complete(SpeechState.Error("Превышено время ожидания результата"))
                        helper?.process?.destroy()
                    }
                }
            }
            try { helper?.let(::sendStop) } catch (_: Exception) {
                complete(SpeechState.Error("Не удалось остановить запись"))
                helper?.process?.destroy()
            }
        }
    }

    override fun cancel() = synchronized(lock) {
        if (!terminal) {
            terminal = true
            stopTimeout?.cancel()
            mutableState.value = SpeechState.Cancelled
            helper?.process?.destroy()
            job.cancel()
        }
    }

    private fun complete(value: SpeechState) = synchronized(lock) {
        if (!terminal) {
            terminal = true
            stopTimeout?.cancel()
            mutableState.value = value
        }
    }

    private fun sendStop(helper: HelperProcess) {
        helper.process.outputStream.write("stop\n".toByteArray(Charsets.UTF_8))
        helper.process.outputStream.flush()
    }
}
