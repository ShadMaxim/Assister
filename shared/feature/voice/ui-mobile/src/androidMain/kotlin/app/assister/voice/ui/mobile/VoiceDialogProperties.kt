package app.assister.voice.ui.mobile

import androidx.compose.ui.window.DialogProperties

internal actual fun voiceDialogProperties(): DialogProperties = DialogProperties(
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = false,
)
