package app.assister.core.speech.impl

import app.assister.core.speech.*

import app.assister.core.coroutines.AppDispatchers
import java.io.ByteArrayOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MacSpeechRecognizerTest {
    private val dispatchers = object : AppDispatchers {
        override val main = Dispatchers.Default
        override val mainImmediate = Dispatchers.Default
        override val io = Dispatchers.IO
        override val default = Dispatchers.Default
    }

    @Test fun capabilitiesReportLocalSupportAndPermissions() = runBlocking {
        val process = FakeProcess()
        process.emit("""{"type":"capabilities","localeSupported":true,"available":true,"onDeviceSupported":false,"microphonePermission":"granted","speechPermission":"undetermined"}""")
        process.finishOutput()
        val recognizer = MacSpeechRecognizer(dispatchers).apply { launchHelper = { HelperProcess(process) } }
        val result = recognizer.capabilities("ru-RU")
        assertTrue(result.localeSupported)
        assertFalse(result.onDeviceSupported)
        assertEquals(SpeechPermission.Granted, result.microphonePermission)
        assertEquals(SpeechPermission.Undetermined, result.speechPermission)
        assertTrue(process.destroyed.get())
    }

    @Test fun stopReturnsFinalTextAndCleansUp() = runBlocking {
        val process = FakeProcess()
        val closed = AtomicInteger()
        val recognizer = MacSpeechRecognizer(dispatchers).apply { launchHelper = { HelperProcess(process) { closed.incrementAndGet() } } }
        val session = recognizer.start(this, "ru-RU", SpeechMode.OnDevice)
        process.emit("""{"type":"listening"}""")
        withTimeout(3_000) { session.state.first { it == SpeechState.Listening } }
        session.stop()
        assertEquals(SpeechState.Finishing, session.state.value)
        assertEquals("stop\n", process.stdin.toString("UTF-8"))
        process.emit("""{"type":"success","text":"Проверить задачу"}""")
        process.finishOutput()
        withTimeout(3_000) { session.state.first { it is SpeechState.Success } }
        assertEquals(SpeechState.Success("Проверить задачу"), session.state.value)
        withTimeout(3_000) { while (closed.get() != 1) delay(10) }
        assertTrue(process.destroyed.get())
    }

    @Test fun errorIsReportedAndProcessIsReleased() = runBlocking {
        val process = FakeProcess()
        val recognizer = MacSpeechRecognizer(dispatchers).apply { launchHelper = { HelperProcess(process) } }
        val session = recognizer.start(this, "ru-RU", SpeechMode.NetworkAllowed)
        process.emit("""{"type":"error","message":"Нет разрешения"}""")
        process.finishOutput()
        withTimeout(3_000) { session.state.first { it is SpeechState.Error } }
        assertEquals(SpeechState.Error("Нет разрешения"), session.state.value)
        withTimeout(3_000) { while (!process.destroyed.get()) delay(10) }
    }

    @Test fun cancellationIgnoresLateResultAndReleasesProcess() = runBlocking {
        val process = FakeProcess()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val closed = AtomicInteger()
        val recognizer = MacSpeechRecognizer(dispatchers).apply {
            launchHelper = { entered.countDown(); release.await(); HelperProcess(process) { closed.incrementAndGet() } }
        }
        val session = recognizer.start(this, "ru-RU", SpeechMode.OnDevice)
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        session.cancel()
        process.emit("""{"type":"success","text":"Поздний ответ"}""")
        process.finishOutput()
        release.countDown()
        withTimeout(3_000) { while (closed.get() != 1) delay(10) }
        assertEquals(SpeechState.Cancelled, session.state.value)
        assertTrue(process.destroyed.get())
    }

    @Test fun cancellingOwnerScopeCancelsSessionAndProcess() = runBlocking {
        val process = FakeProcess()
        val recognizer = MacSpeechRecognizer(dispatchers).apply { launchHelper = { HelperProcess(process) } }
        val owner = Job()
        val session = recognizer.start(CoroutineScope(owner + Dispatchers.IO), "ru-RU", SpeechMode.OnDevice)
        process.emit("""{"type":"listening"}""")
        withTimeout(3_000) { session.state.first { it == SpeechState.Listening } }
        owner.cancel()
        assertEquals(SpeechState.Cancelled, session.state.value)
        assertTrue(process.destroyed.get())
        process.finishOutput()
        withTimeout(3_000) { owner.join() }
    }

    @Test fun bundledHelperReportsCapabilitiesOnMac() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Mac")) return@runBlocking
        val result = MacSpeechRecognizer(dispatchers).capabilities("ru-RU")
        assertEquals(SpeechModelStatus.SystemManaged, result.modelStatus)
    }

    @Test fun bundledHelperRejectsUnsupportedLocaleWithoutRecording() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Mac")) return@runBlocking
        val recognizer = MacSpeechRecognizer(dispatchers)
        if (recognizer.capabilities("zz-ZZ").localeSupported) return@runBlocking
        val session = recognizer.start(this, "zz-ZZ", SpeechMode.OnDevice)
        withTimeout(10_000) { session.state.first { it is SpeechState.Error } }
        assertTrue(session.state.value is SpeechState.Error)
    }

    @Test fun permissionRequestParsesResultAndReleasesHelper() = runBlocking {
        val process = FakeProcess()
        process.emit("""{"type":"permissions","microphonePermission":"granted","speechPermission":"denied"}""")
        process.finishOutput()
        var arguments: List<String>? = null
        val recognizer = MacSpeechRecognizer(dispatchers).apply { launchHelper = { args -> arguments = args; HelperProcess(process) } }
        assertEquals(SpeechPermissions(SpeechPermission.Granted, SpeechPermission.Denied), recognizer.requestPermissions())
        assertEquals(listOf("request-permissions"), arguments)
        assertTrue(process.destroyed.get())
    }

    @Test fun cancellingPermissionRequestTerminatesHelper() = runBlocking {
        val entered = CountDownLatch(1)
        val destroyed = AtomicBoolean()
        val process = object : Process() {
            override fun getOutputStream() = ByteArrayOutputStream()
            override fun getInputStream() = java.io.ByteArrayInputStream(byteArrayOf())
            override fun getErrorStream() = java.io.ByteArrayInputStream(byteArrayOf())
            override fun waitFor(): Int = 0
            override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
                if (destroyed.get()) return true
                entered.countDown()
                CountDownLatch(1).await()
                return true
            }
            override fun exitValue() = 0
            override fun destroy() { destroyed.set(true) }
            override fun isAlive() = !destroyed.get()
        }
        val recognizer = MacSpeechRecognizer(dispatchers).apply { launchHelper = { HelperProcess(process) } }
        val job = launch(Dispatchers.IO) { recognizer.requestPermissions() }
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        withTimeout(3_000) { job.cancelAndJoin() }
        assertTrue(destroyed.get())
    }

    @Test fun partialTextIsDeliveredAndLatePartialAfterStopIsIgnored() = runBlocking {
        val process = FakeProcess()
        val recognizer = MacSpeechRecognizer(dispatchers).apply { launchHelper = { HelperProcess(process) } }
        val session = recognizer.start(this, "ru-RU", SpeechMode.OnDevice)
        process.emit("""{"type":"listening"}""")
        withTimeout(3_000) { session.state.first { it == SpeechState.Listening } }
        process.emit("""{"type":"partial","text":"Добавь задачу"}""")
        withTimeout(3_000) { session.state.first { it == SpeechState.Partial("Добавь задачу") } }
        session.stop()
        process.emit("""{"type":"partial","text":"Запоздавший текст"}""")
        process.emit("""{"type":"success","text":"Добавь задачу"}""")
        process.finishOutput()
        withTimeout(3_000) { session.state.first { it is SpeechState.Success } }
        assertEquals(SpeechState.Success("Добавь задачу"), session.state.value)
    }

    private class FakeProcess : Process() {
        private val stdout = PipedInputStream()
        private val writer = PipedOutputStream(stdout)
        val stdin = ByteArrayOutputStream()
        val destroyed = AtomicBoolean()
        fun emit(value: String) { writer.write((value + "\n").toByteArray()); writer.flush() }
        fun finishOutput() = writer.close()
        override fun getOutputStream() = stdin
        override fun getInputStream() = stdout
        override fun getErrorStream() = java.io.ByteArrayInputStream(byteArrayOf())
        override fun waitFor(): Int = 0
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = true
        override fun exitValue(): Int = 0
        override fun destroy() { destroyed.set(true) }
        override fun destroyForcibly(): Process { destroy(); return this }
        override fun isAlive(): Boolean = !destroyed.get()
    }
}
