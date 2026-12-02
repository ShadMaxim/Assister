package app.assister.board.ui

import androidx.compose.runtime.Composable

@Composable
internal expect fun AndroidCardBackHandler(enabled: Boolean, onBack: () -> Unit)
