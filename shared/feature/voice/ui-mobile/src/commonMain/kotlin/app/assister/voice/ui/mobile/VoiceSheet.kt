package app.assister.voice.ui.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.voice.api.*

@Composable
fun VoiceSheet(component: VoiceComponent) {
    val state by component.uiState.collectAsState()
    Dialog(
        onDismissRequest = { component.onIntent(VoiceIntent.Dismiss) },
        properties = voiceDialogProperties(),
        content = {
            VoiceSheetContent(state, component::onIntent)
        },
    )
}

internal expect fun voiceDialogProperties(): DialogProperties
