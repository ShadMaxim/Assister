package app.assister.board.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.board.api.ArchiveComponent
import app.assister.board.api.ArchiveUiState
import app.assister.board.ui.preview.previewArchive
import app.assister.board.ui.preview.previewArchiveComponent
import app.assister.core.ui.preview.AssisterPreview

@Composable
fun ArchiveContent(
    component: ArchiveComponent,
    modifier: Modifier = Modifier,
    selectedProjectId: String? = null,
) {
    val state by component.uiState.collectAsState()
    ArchiveScreen(
        state = state,
        onRestore = component::restore,
        onBack = component::close,
        modifier = modifier,
        onRequestDelete = component::requestDelete,
        onCancelDelete = component::cancelDelete,
        onConfirmDelete = component::confirmDelete,
        selectedProjectId = selectedProjectId,
    )
}

@Composable
@Preview(name = "Архив проектов", widthDp = 690, heightDp = 440)
private fun ArchiveContent_ProjectsPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveContent(remember { previewArchiveComponent(previewArchive) }, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Пустой архив", widthDp = 690, heightDp = 440)
private fun ArchiveContent_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveContent(remember { previewArchiveComponent(ArchiveUiState(projects = emptyList())) }, Modifier.fillMaxSize())
    }
}
