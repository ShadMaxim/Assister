package app.assister.quickadd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.QuickAddIntent
import app.assister.quickadd.api.QuickAddUiState
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.quickadd.ui.preview.previewQuickAdd
import app.assister.quickadd.ui.preview.previewQuickAddCandidates
import app.assister.quickadd.ui.preview.previewQuickAddResult

@Composable
fun QuickAddNote(state: QuickAddUiState, onIntent: (QuickAddIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val result = state.result
    when {
        result != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingL)) {
            Column(Modifier.weight(1f)) {
                Text(result.message, style = typography.bodyStrong, color = colors.accentText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                result.destination?.let { Text(it, style = typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            val undoId = result.undoId
            if (undoId != null && !result.undone) {
                Text(
                    text = "Отменить",
                    modifier = Modifier.clickable(enabled = !result.busy, role = Role.Button) { onIntent(QuickAddIntent.Undo(undoId)) }
                        .padding(QuickAddScreenDimens.spacingS),
                    style = typography.bodyStrong,
                    color = if (result.busy) colors.textMuted else colors.textPrimary,
                )
            }
        }
        state.candidates.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(QuickAddScreenDimens.spacingXs)) {
            Text("Какую карточку отметить выполненной?", style = typography.caption, color = colors.textSecondary)
            state.candidates.forEach { card ->
                Column(
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !state.submitting, role = Role.Button) { onIntent(QuickAddIntent.ConfirmCompletion(card.id)) }
                        .padding(vertical = QuickAddScreenDimens.spacingXs),
                    content = {
                        Text(card.title, style = typography.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(card.place, style = typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
            state.message?.takeIf { state.isError }?.let { Text(it, style = typography.caption, color = colors.danger) }
        }
        state.message != null -> Text(
            text = state.message!!,
            style = typography.caption,
            color = if (state.isError) colors.danger else colors.textSecondary,
        )
    }
}

@Composable
private fun QuickAddNotePreview(state: QuickAddUiState) {
    AssisterPreview { QuickAddNote(state) {} }
}

@Composable
@Preview(name = "Подсказка", widthDp = 600)
private fun QuickAddNote_HintPreview() = QuickAddNotePreview(previewQuickAdd)

@Composable
@Preview(name = "Ошибка", widthDp = 600)
private fun QuickAddNote_ErrorPreview() = QuickAddNotePreview(previewQuickAdd.copy(message = "Проект «Дача» не найден.", isError = true))

@Composable
@Preview(name = "Выбор карточки", widthDp = 600)
private fun QuickAddNote_CandidatesPreview() = QuickAddNotePreview(previewQuickAddCandidates)

@Composable
@Preview(name = "Выбор карточки с ошибкой", widthDp = 600)
private fun QuickAddNote_CandidatesErrorPreview() = QuickAddNotePreview(previewQuickAddCandidates.copy(message = "Не удалось отметить карточку.", isError = true))

@Composable
@Preview(name = "Добавлено", widthDp = 600)
private fun QuickAddNote_ResultPreview() = QuickAddNotePreview(previewQuickAdd.copy(result = previewQuickAddResult))

@Composable
@Preview(name = "Отмена выполняется", widthDp = 600)
private fun QuickAddNote_UndoBusyPreview() = QuickAddNotePreview(previewQuickAdd.copy(result = previewQuickAddResult.copy(busy = true)))

@Composable
@Preview(name = "Без отмены", widthDp = 600)
private fun QuickAddNote_NoUndoPreview() = QuickAddNotePreview(previewQuickAdd.copy(result = previewQuickAddResult.copy(message = "Карточка отмечена выполненной", undoId = null)))
