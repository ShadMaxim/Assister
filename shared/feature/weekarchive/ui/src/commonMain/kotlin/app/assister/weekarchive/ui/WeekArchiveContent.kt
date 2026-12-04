package app.assister.weekarchive.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.preview.AssisterPreview
import app.assister.weekarchive.api.WeekArchiveComponent
import app.assister.weekarchive.ui.preview.previewWeekArchive
import app.assister.weekarchive.ui.preview.previewWeekArchiveComponent

@Composable
fun WeekArchiveContent(component: WeekArchiveComponent, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    WeekArchiveScreen(state, component::selectWeek, onBack, modifier, component::selectCard, component::returnCard)
}

@Composable
@Preview(name = "Архив недели", widthDp = 900, heightDp = 590)
private fun WeekArchiveContent_ProjectPreview() {
    AssisterPreview(padding = 0.dp) {
        WeekArchiveContent(remember { previewWeekArchiveComponent(previewWeekArchive) }, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Архив Входящих", widthDp = 900, heightDp = 590)
private fun WeekArchiveContent_InboxPreview() {
    AssisterPreview(padding = 0.dp) {
        WeekArchiveContent(remember { previewWeekArchiveComponent(previewWeekArchive.copy(projectName = "Входящие", isInbox = true)) }, {}, Modifier.fillMaxSize())
    }
}
