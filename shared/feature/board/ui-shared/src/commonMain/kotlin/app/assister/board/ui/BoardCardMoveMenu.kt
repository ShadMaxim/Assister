package app.assister.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.ColumnItem
import app.assister.board.ui.preview.previewBoard
import app.assister.board.ui.preview.previewBoardColumn
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterTheme
import app.assister.board.ui.preview.previewCustomColumn

@Composable
fun BoardCardMoveMenu(columns: List<ColumnItem>, currentColumnId: String, onMove: (String) -> Unit) {
    val color = AssisterTheme.colors.textPrimary
    columns.filter { it.id != currentColumnId }.forEach { target ->
        DropdownMenuItem(text = { Text(target.title, color = color) }, onClick = { onMove(target.id) })
    }
}

@Composable
@Preview(name = "Колонки назначения", widthDp = 280)
private fun BoardCardMoveMenu_ColumnsPreview() {
    AssisterPreview {
        Column(Modifier.background(AssisterTheme.colors.surfaceRaised)) {
            BoardCardMoveMenu(previewBoard.columns, previewBoardColumn.id, onMove = {})
        }
    }
}

@Composable
@Preview(name = "Из пользовательской колонки")
private fun BoardCardMoveMenu_FromCustomPreview() {
    AssisterPreview {
        Column(Modifier.background(AssisterTheme.colors.surfaceRaised)) {
            BoardCardMoveMenu(previewBoard.columns, previewCustomColumn.id, onMove = {})
        }
    }
}
