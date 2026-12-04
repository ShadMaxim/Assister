package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.preview.AssisterPreview
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.ui.preview.previewInbox
import app.assister.inbox.ui.preview.previewInboxComponent
import app.assister.inbox.ui.preview.previewInboxTriage

@Composable
fun InboxContent(component: InboxComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    InboxScreen(state, component::onIntent, modifier)
}

@Composable
@Preview(name = "Входящие", widthDp = 950, heightDp = 640)
private fun InboxContent_CardsPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxContent(remember { previewInboxComponent(previewInbox) }, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Разбор карточки", widthDp = 950, heightDp = 640)
private fun InboxContent_TriagePreview() {
    AssisterPreview(padding = 0.dp) {
        InboxContent(remember { previewInboxComponent(previewInbox.copy(triage = previewInboxTriage)) }, Modifier.fillMaxSize())
    }
}
