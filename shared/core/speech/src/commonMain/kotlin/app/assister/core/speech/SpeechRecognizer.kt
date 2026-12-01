package app.assister.core.speech

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** Платформенный источник распознанной речи. Жизненным циклом сессии владеет переданный scope. */
interface SpeechRecognizer {
    suspend fun capabilities(locale: String): SpeechCapabilities
    /** Системные запросы только после явной попытки записи. */
    suspend fun requestPermissions(): SpeechPermissions
    fun start(scope: CoroutineScope, locale: String, mode: SpeechMode): SpeechSession
    fun start(scope: CoroutineScope, locale: String, mode: SpeechMode, contextualStrings: List<String>): SpeechSession = start(scope, locale, mode)
}

interface SpeechContextPreferences {
    var enabled: Boolean
}

@dev.zacsweers.metro.Inject
@dev.zacsweers.metro.ContributesBinding(dev.zacsweers.metro.AppScope::class)
class InMemorySpeechContextPreferences : SpeechContextPreferences {
    override var enabled: Boolean = true
}

enum class SpeechMode { OnDevice, NetworkAllowed }

data class SpeechCapabilities(
    val localeSupported: Boolean,
    val available: Boolean,
    val onDeviceSupported: Boolean,
    /** Apple управляет моделью самостоятельно и не сообщает прогресс её загрузки. */
    val modelStatus: SpeechModelStatus,
    val microphonePermission: SpeechPermission,
    val speechPermission: SpeechPermission,
)

enum class SpeechModelStatus { SystemManaged }

data class SpeechPermissions(val microphone: SpeechPermission, val speech: SpeechPermission)

enum class SpeechPermission { Granted, Denied, Undetermined, Restricted }

sealed interface SpeechState {
    data object Starting : SpeechState
    data object Listening : SpeechState
    /** Промежуточный текст не означает завершения распознавания. */
    data class Partial(val text: String) : SpeechState
    data object Finishing : SpeechState
    data class Success(val text: String) : SpeechState
    data class Error(val message: String) : SpeechState
    data object Cancelled : SpeechState
}

interface SpeechSession {
    val state: StateFlow<SpeechState>
    /** Завершить запись и дождаться итогового текста. */
    fun stop()
    /** Отменить распознавание и освободить ресурсы. */
    fun cancel()
}
