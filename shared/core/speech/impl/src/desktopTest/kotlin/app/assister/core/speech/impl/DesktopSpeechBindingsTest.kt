package app.assister.core.speech.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.platform.HostOs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class DesktopSpeechBindingsTest {
    private val dispatchers = object : AppDispatchers {
        override val main = Dispatchers.Default
        override val mainImmediate = Dispatchers.Default
        override val io = Dispatchers.IO
        override val default = Dispatchers.Default
    }

    @Test fun macOsUsesAppleRecognizer() {
        assertIs<MacSpeechRecognizer>(DesktopSpeechBindings.speechRecognizer(HostOs.MacOs, dispatchers))
    }

    @Test fun windowsReportsSpeechAsUnavailableWithoutLaunchingHelper() = runBlocking {
        val recognizer = DesktopSpeechBindings.speechRecognizer(HostOs.Windows, dispatchers)
        assertSame(UnavailableSpeechRecognizer, recognizer)
        assertFalse(recognizer.capabilities("ru-RU").available)
    }
}
