package app.assister.core.speech

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Речь на Android пока недоступна: платформенный движок подключается в задаче A16. */
@ContributesBinding(AppScope::class)
class UnavailableSpeechRecognizer : SpeechRecognizer {
    override suspend fun capabilities(locale: String): SpeechCapabilities = SpeechCapabilities(
        localeSupported = false,
        available = false,
        onDeviceSupported = false,
        modelStatus = SpeechModelStatus.SystemManaged,
        microphonePermission = SpeechPermission.Restricted,
        speechPermission = SpeechPermission.Restricted,
    )

    override suspend fun requestPermissions(): SpeechPermissions =
        SpeechPermissions(microphone = SpeechPermission.Restricted, speech = SpeechPermission.Restricted)

    override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode): SpeechSession = UnavailableSession

    private object UnavailableSession : SpeechSession {
        private val mutableState = MutableStateFlow<SpeechState>(SpeechState.Error("Распознавание речи на Android пока недоступно"))
        override val state: StateFlow<SpeechState> = mutableState.asStateFlow()
        override fun stop() = Unit
        override fun cancel() = Unit
    }
}
