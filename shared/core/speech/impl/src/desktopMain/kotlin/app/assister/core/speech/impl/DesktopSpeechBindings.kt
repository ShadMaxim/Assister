package app.assister.core.speech.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.platform.HostOs
import app.assister.core.speech.SpeechRecognizer
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** На macOS — системное распознавание Apple, на Windows и Linux распознавания пока нет (N06). */
@BindingContainer
@ContributesTo(AppScope::class)
object DesktopSpeechBindings {
    @Provides
    fun speechRecognizer(hostOs: HostOs, dispatchers: AppDispatchers): SpeechRecognizer = when (hostOs) {
        HostOs.MacOs -> MacSpeechRecognizer(dispatchers)
        HostOs.Windows, HostOs.Linux, HostOs.Android -> UnavailableSpeechRecognizer
    }
}
