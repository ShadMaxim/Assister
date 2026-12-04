package app.assister.search.ui

import androidx.compose.runtime.Composable

@Composable
internal expect fun AndroidSearchBackHandler(enabled: Boolean, onBack: () -> Unit)
