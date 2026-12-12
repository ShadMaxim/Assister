package app.assister.board.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardIntent
import app.assister.board.api.CardDetailsItem
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.collections.immutable.persistentListOf

private object ChecklistSectionDimens {
    val spacingXs = AssisterSpacing.xs
    val spacingM = AssisterSpacing.m
}

@Composable
fun ChecklistSection(card: CardDetailsItem, onIntent: (BoardIntent) -> Unit, returnFocus: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    var adding by rememberSaveable(card.id) { mutableStateOf(false) }
    var draft by rememberSaveable(card.id) { mutableStateOf("") }
    var submittedVersion by rememberSaveable(card.id) { mutableStateOf<Int?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(adding) { if (adding && !card.checklistAdding) focus.requestFocus() }
    LaunchedEffect(card.checklistAddVersion, submittedVersion) {
        val previous = submittedVersion
        if (previous != null && card.checklistAddVersion > previous) {
            draft = ""; adding = false; submittedVersion = null
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(ChecklistSectionDimens.spacingXs)) {
        Text("ЧЕК-ЛИСТ ${card.checklist.count { it.isDone }}/${card.checklist.size}", style = typography.meta, color = colors.textMuted)
        card.checklist.forEach { item ->
            androidx.compose.runtime.key(item.id) { ChecklistRow(item, onIntent, returnFocus) }
        }
        if (adding) {
            fun save() {
                if (!card.checklistAdding && draft.isNotBlank()) {
                    submittedVersion = card.checklistAddVersion
                    onIntent(BoardIntent.AddChecklistItem(card.id, draft.trim()))
                }
            }
            AssisterTextField(
                value = draft,
                onValueChange = { if (!card.checklistAdding) { draft = it; submittedVersion = null } },
                placeholder = "Новый пункт",
                onSubmit = ::save,
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Новый пункт чек-листа" }.onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                        if (!card.checklistAdding) { adding = false; draft = ""; submittedVersion = null; returnFocus() }; true
                    } else false
                },
            )
            if (card.checklistAddError && submittedVersion != null) Text("Не удалось добавить пункт. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
            Row(horizontalArrangement = Arrangement.spacedBy(ChecklistSectionDimens.spacingM)) {
                Text("Добавить", Modifier.semantics { contentDescription = "Сохранить новый пункт" }.clickable(enabled = !card.checklistAdding, role = Role.Button, onClick = ::save).padding(ChecklistSectionDimens.spacingXs), style = typography.caption, color = colors.textPrimary)
                Text("Отмена", Modifier.clickable(enabled = !card.checklistAdding, role = Role.Button) { adding = false; draft = ""; submittedVersion = null; returnFocus() }.padding(ChecklistSectionDimens.spacingXs), style = typography.caption, color = colors.textMuted)
            }
        } else {
            Text("+ пункт", Modifier.semantics { contentDescription = "Добавить пункт чек-листа" }.clickable(role = Role.Button) { adding = true }.padding(ChecklistSectionDimens.spacingXs), style = typography.caption, color = colors.textMuted)
        }
    }
}

@Composable
@Preview(name = "Чек-лист", widthDp = 355)
private fun ChecklistSection_ChecklistPreview() {
    AssisterPreview {
        ChecklistSection(previewCardDetails, {}, {})
    }
}

@Composable
@Preview(name = "Пустой чек-лист", widthDp = 355)
private fun ChecklistSection_EmptyPreview() {
    AssisterPreview {
        ChecklistSection(previewCardDetails.copy(checklist = persistentListOf()), {}, {})
    }
}

@Composable
@Preview(name = "Ошибка", widthDp = 355)
private fun ChecklistSection_ErrorPreview() {
    AssisterPreview {
        ChecklistSection(previewCardDetails.copy(checklistAddError = true), {}, {})
    }
}

@Composable
@Preview(name = "Добавление пункта", widthDp = 355)
private fun ChecklistSection_AddingPreview() {
    AssisterPreview { ChecklistSection(previewCardDetails.copy(checklistAdding = true), {}, {}) }
}
