package app.assister.core.speech.impl

import app.assister.core.speech.SpeechCapabilities
import app.assister.core.speech.SpeechMode
import app.assister.core.speech.SpeechModelStatus
import app.assister.core.speech.SpeechPermission
import app.assister.core.speech.SpeechPermissions
import app.assister.core.speech.SpeechRecognizer
import app.assister.core.speech.SpeechSession
import app.assister.core.speech.SpeechState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Распознавания на этой системе нет: настройки показывают «недоступно», команды вводятся текстом. */
internal object UnavailableSpeechRecognizer : SpeechRecognizer {
    override suspend fun capabilities(locale: String) = SpeechCapabilities(
        localeSupported = false,
        available = false,
        onDeviceSupported = false,
        modelStatus = SpeechModelStatus.SystemManaged,
        microphonePermission = SpeechPermission.Restricted,
        speechPermission = SpeechPermission.Restricted,
    )

    override suspend fun requestPermissions() = SpeechPermissions(SpeechPermission.Restricted, SpeechPermission.Restricted)

    override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode): SpeechSession = UnavailableSession

    private object UnavailableSession : SpeechSession {
        override val state: StateFlow<SpeechState> = MutableStateFlow(SpeechState.Error("Распознавание речи недоступно на этой системе"))
        override fun stop() = Unit
        override fun cancel() = Unit
    }
}
