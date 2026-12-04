package app.assister.settings.impl

import app.assister.core.speech.SpeechCapabilities
import app.assister.core.speech.SpeechRecognizer
import dev.zacsweers.metro.Inject

/** Доступность распознавания русской речи для экрана настроек; разрешения не запрашивает. */
@Inject
class SpeechAvailabilityUseCase(private val recognizer: SpeechRecognizer) {
    suspend operator fun invoke(): SpeechCapabilities = recognizer.capabilities("ru-RU")
}
