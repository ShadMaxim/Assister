package app.assister.inbox.ui.mobile

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import app.assister.inbox.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.inbox.api.*

@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun InboxContent(component: InboxComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    // Системное «назад» сначала отменяет разбор карточки; когда можно отменить, решает компонент.
    BackHandler(enabled = state.triage != null) { component.onIntent(InboxIntent.Back) }
    InboxScreen(state, component::onIntent, { component.onIntent(InboxIntent.ShowArchive) }, modifier)
}
