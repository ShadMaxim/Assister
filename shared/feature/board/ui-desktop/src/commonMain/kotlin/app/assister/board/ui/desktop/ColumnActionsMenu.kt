package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterTheme

@Composable
internal fun ColumnActionsMenu(
    isCustom: Boolean,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    val colors = AssisterTheme.colors
    DropdownMenuItem(text = { Text("Переименовать", color = colors.textPrimary) }, onClick = onRename)
    if (isCustom) {
        DropdownMenuItem(text = { Text("Влево", color = colors.textPrimary) }, enabled = canMoveLeft, onClick = { onMove(-1) })
        DropdownMenuItem(text = { Text("Вправо", color = colors.textPrimary) }, enabled = canMoveRight, onClick = { onMove(1) })
        DropdownMenuItem(text = { Text("Удалить", color = colors.danger) }, onClick = onDelete)
    }
}

@Composable
@Preview(name = "Системная колонка", widthDp = 250)
private fun ColumnActionsMenu_SystemPreview() {
    AssisterPreview {
        Column(Modifier.background(AssisterTheme.colors.surfaceRaised)) {
            ColumnActionsMenu(isCustom = false, canMoveLeft = false, canMoveRight = false, onRename = {}, onMove = {}, onDelete = {})
        }
    }
}

@Composable
@Preview(name = "Пользовательская колонка", widthDp = 250)
private fun ColumnActionsMenu_CustomPreview() {
    AssisterPreview {
        Column(Modifier.background(AssisterTheme.colors.surfaceRaised)) {
            ColumnActionsMenu(isCustom = true, canMoveLeft = true, canMoveRight = false, onRename = {}, onMove = {}, onDelete = {})
        }
    }
}

@Composable
@Preview(name = "Можно двигать в обе стороны")
private fun ColumnActionsMenu_BothDirectionsPreview() {
    AssisterPreview {
        Column(Modifier.background(AssisterTheme.colors.surfaceRaised)) {
            ColumnActionsMenu(isCustom = true, canMoveLeft = true, canMoveRight = true, onRename = {}, onMove = {}, onDelete = {})
        }
    }
}
