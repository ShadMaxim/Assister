package app.assister.voice.ui.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.voice.api.*

@Composable
fun VoiceDialog(component: VoiceComponent) {
    val state by component.uiState.collectAsState()
    Dialog(onDismissRequest = { component.onIntent(VoiceIntent.Dismiss) }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true)) {
        VoiceScreen(state, component::onIntent)
    }
}
