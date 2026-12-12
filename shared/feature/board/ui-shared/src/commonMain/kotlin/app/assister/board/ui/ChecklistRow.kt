package app.assister.board.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardIntent
import app.assister.board.api.ChecklistEntry
import app.assister.board.ui.preview.previewChecklistEntry
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object ChecklistRowDimens {
    val navItem = AssisterSizes.Desktop.navItem
    val spacingXs = AssisterSpacing.xs
}

@Composable
fun ChecklistRow(item: ChecklistEntry, onIntent: (BoardIntent) -> Unit, returnFocus: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    var editing by rememberSaveable(item.id) { mutableStateOf(false) }
    var draft by rememberSaveable(item.id) { mutableStateOf("") }
    var submitted by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(editing) { if (editing && !item.busy) focus.requestFocus() }
    LaunchedEffect(item.title, item.busy, item.error, submitted) {
        if (submitted != null && !item.busy && !item.error && item.title == submitted) { editing = false; submitted = null }
    }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = ChecklistRowDimens.navItem),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ChecklistRowDimens.spacingXs),
            content = {
            Box(
                modifier = Modifier.size(ChecklistRowDimens.navItem).semantics { contentDescription = "Статус пункта ${item.title}" }
                    .clickable(enabled = !item.busy, role = Role.Checkbox) { onIntent(BoardIntent.SetChecklistItemDone(item.id, !item.isDone)) },
                contentAlignment = Alignment.Center,
                content = {
                AssisterCheckbox(item.isDone, { if (!item.busy) onIntent(BoardIntent.SetChecklistItemDone(item.id, it)) })
            },
            )
            if (editing) {
                fun save() { if (!item.busy && draft.isNotBlank()) { submitted = draft.trim(); onIntent(BoardIntent.RenameChecklistItem(item.id, draft.trim())) } }
                AssisterTextField(
                    value = draft,
                    onValueChange = { if (!item.busy) { draft = it; submitted = null } },
                    placeholder = "Пункт",
                    onSubmit = ::save,
                    modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Редактировать пункт ${item.id}" }.onPreviewKeyEvent { event ->
                        if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) { if (!item.busy) { editing = false; submitted = null; returnFocus() }; true } else false
                    },
                )
            } else {
                Text(
                    text = item.title,
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Изменить пункт ${item.title}" }
                        .clickable(enabled = !item.busy, role = Role.Button) { draft = item.title; submitted = null; editing = true }.padding(vertical = ChecklistRowDimens.spacingXs),
                    style = typography.body,
                    color = if (item.isDone) colors.textDone else colors.textPrimary,
                    textDecoration = if (item.isDone) TextDecoration.LineThrough else TextDecoration.None,
                )
            }
            Box(
                modifier = Modifier.size(ChecklistRowDimens.navItem).semantics { contentDescription = "Удалить пункт ${item.title}" }
                    .clickable(enabled = !item.busy, role = Role.Button) { onIntent(BoardIntent.DeleteChecklistItem(item.id)) },
                contentAlignment = Alignment.Center,
                content = {
                Text("×", style = typography.body, color = colors.textMuted)
            },
            )
        },
        )
        if (item.error) Text("Не удалось изменить пункт. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
    }
}

@Composable
@Preview(name = "Открытый пункт", widthDp = 355)
private fun ChecklistRow_OpenPreview() {
    AssisterPreview {
        ChecklistRow(previewChecklistEntry, {}, {})
    }
}

@Composable
@Preview(name = "Выполненный пункт", widthDp = 355)
private fun ChecklistRow_DonePreview() {
    AssisterPreview {
        ChecklistRow(previewChecklistEntry.copy(isDone = true), {}, {})
    }
}

@Composable
@Preview(name = "Ошибка сохранения", widthDp = 355)
private fun ChecklistRow_ErrorPreview() {
    AssisterPreview {
        ChecklistRow(previewChecklistEntry.copy(error = true), {}, {})
    }
}

@Composable
@Preview(name = "Сохраняется", widthDp = 355)
private fun ChecklistRow_BusyPreview() {
    AssisterPreview { ChecklistRow(previewChecklistEntry.copy(busy = true), {}, {}) }
}
