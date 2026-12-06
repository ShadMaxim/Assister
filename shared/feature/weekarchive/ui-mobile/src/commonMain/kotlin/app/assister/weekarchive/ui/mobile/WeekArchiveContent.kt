package app.assister.weekarchive.ui.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.weekarchive.api.WeekArchiveComponent

@Composable
fun WeekArchiveContent(component: WeekArchiveComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    WeekArchiveScreen(state, component::selectWeek, component::selectCard, component::returnCard, component::close, modifier)
}
