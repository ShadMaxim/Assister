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
import app.assister.board.api.BoardIntent
import app.assister.board.api.CardDetailsItem
import app.assister.board.api.ChecklistEntry
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

@Composable
internal fun ChecklistSection(card: CardDetailsItem, onIntent: (BoardIntent) -> Unit, returnFocus: () -> Unit) {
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
    Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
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
            AssisterTextField(draft, { if (!card.checklistAdding) { draft = it; submittedVersion = null } }, "Новый пункт", ::save,
                Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Новый пункт чек-листа" }.onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                        if (!card.checklistAdding) { adding = false; draft = ""; submittedVersion = null; returnFocus() }; true
                    } else false
                })
            if (card.checklistAddError && submittedVersion != null) Text("Не удалось добавить пункт. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
            Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
                Text("Добавить", Modifier.semantics { contentDescription = "Сохранить новый пункт" }.clickable(enabled = !card.checklistAdding, role = Role.Button, onClick = ::save).padding(AssisterSpacing.xs), style = typography.caption, color = colors.textPrimary)
                Text("Отмена", Modifier.clickable(enabled = !card.checklistAdding, role = Role.Button) { adding = false; draft = ""; submittedVersion = null; returnFocus() }.padding(AssisterSpacing.xs), style = typography.caption, color = colors.textMuted)
            }
        } else {
            Text("+ пункт", Modifier.semantics { contentDescription = "Добавить пункт чек-листа" }.clickable(role = Role.Button) { adding = true }.padding(AssisterSpacing.xs), style = typography.caption, color = colors.textMuted)
        }
    }
}

@Composable
private fun ChecklistRow(item: ChecklistEntry, onIntent: (BoardIntent) -> Unit, returnFocus: () -> Unit) {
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
        Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Desktop.navItem), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
            Box(Modifier.size(AssisterSizes.Desktop.navItem).semantics { contentDescription = "Статус пункта ${item.title}" }
                .clickable(enabled = !item.busy, role = Role.Checkbox) { onIntent(BoardIntent.SetChecklistItemDone(item.id, !item.isDone)) }, contentAlignment = Alignment.Center) {
                AssisterCheckbox(item.isDone, { if (!item.busy) onIntent(BoardIntent.SetChecklistItemDone(item.id, it)) })
            }
            if (editing) {
                fun save() { if (!item.busy && draft.isNotBlank()) { submitted = draft.trim(); onIntent(BoardIntent.RenameChecklistItem(item.id, draft.trim())) } }
                AssisterTextField(draft, { if (!item.busy) { draft = it; submitted = null } }, "Пункт", ::save,
                    Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Редактировать пункт ${item.id}" }.onPreviewKeyEvent { event ->
                        if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) { if (!item.busy) { editing = false; submitted = null; returnFocus() }; true } else false
                    })
            } else {
                Text(item.title, Modifier.weight(1f).semantics { contentDescription = "Изменить пункт ${item.title}" }
                    .clickable(enabled = !item.busy, role = Role.Button) { draft = item.title; submitted = null; editing = true }.padding(vertical = AssisterSpacing.xs),
                    style = typography.body, color = if (item.isDone) colors.textDone else colors.textPrimary,
                    textDecoration = if (item.isDone) TextDecoration.LineThrough else TextDecoration.None)
            }
            Box(Modifier.size(AssisterSizes.Desktop.navItem).semantics { contentDescription = "Удалить пункт ${item.title}" }
                .clickable(enabled = !item.busy, role = Role.Button) { onIntent(BoardIntent.DeleteChecklistItem(item.id)) }, contentAlignment = Alignment.Center) {
                Text("×", style = typography.body, color = colors.textMuted)
            }
        }
        if (item.error) Text("Не удалось изменить пункт. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
    }
}
