package app.assister.settings.impl

import app.assister.core.speech.SpeechCapabilities
import app.assister.core.speech.SpeechModelStatus
import app.assister.core.speech.SpeechPermission
import kotlin.test.Test
import kotlin.test.assertTrue

class SpeechStatusTest {
    private val caps = SpeechCapabilities(true, true, true, SpeechModelStatus.SystemManaged, SpeechPermission.Granted, SpeechPermission.Granted)
    @Test fun reflectsAdapterAvailabilityModeAndPermissions() {
        val firstRun = caps.copy(available = false, microphonePermission = SpeechPermission.Undetermined, speechPermission = SpeechPermission.Granted)
        assertTrue(speechStatus(firstRun, false).second.contains("при начале записи"))
        assertTrue(speechStatus(null, true).first.contains("Проверяем"))
        assertTrue(speechStatus(null, false).first.contains("недоступно"))
        assertTrue(speechStatus(caps.copy(localeSupported = false), false).first.contains("недоступно"))
        assertTrue(speechStatus(caps, false).first.contains("на устройстве"))
        assertTrue(speechStatus(caps.copy(onDeviceSupported = false), false).first.contains("сеть Apple"))
        assertTrue(speechStatus(caps.copy(microphonePermission = SpeechPermission.Denied), false).second.contains("микрофону"))
        assertTrue(speechStatus(caps.copy(speechPermission = SpeechPermission.Restricted), false).second.contains("распознаванию"))
        assertTrue(speechStatus(caps.copy(speechPermission = SpeechPermission.Undetermined), false).second.contains("при начале записи"))
    }
}
