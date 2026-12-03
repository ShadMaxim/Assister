package app.assister.inbox.ui

import androidx.compose.runtime.Composable

@Composable
internal expect fun AndroidInboxBackHandler(enabled: Boolean, onBack: () -> Unit)
