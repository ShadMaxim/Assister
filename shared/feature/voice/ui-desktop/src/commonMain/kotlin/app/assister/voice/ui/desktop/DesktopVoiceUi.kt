package app.assister.voice.ui.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.voice.api.VoiceComponent
import app.assister.voice.api.VoiceUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DesktopVoiceUi : VoiceUi {
    @Composable
    override fun Content(component: VoiceComponent, modifier: Modifier) {
        VoiceDialog(component)
    }
}
