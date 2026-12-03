package app.assister.root.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.api.*
import kotlinx.coroutines.launch

@Composable
internal fun AndroidSearchContent(component: SearchComponent, onDismiss: () -> Unit, onEditCommand: (String) -> Unit, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    AndroidSearchBackHandler(true) {
        if (!state.saving) {
            if (state.deadlineEditor != null) component.onIntent(SearchIntent.CancelDeadline) else onDismiss()
        }
    }
    AndroidSearchScreen(state, { intent ->
        if (intent == SearchIntent.EditTextCommand && state.textCommand != null) onEditCommand(state.query)
        else component.onIntent(intent)
    }, onDismiss, modifier)
}

@Composable
internal fun AndroidSearchScreen(state: SearchUiState, onIntent: (SearchIntent) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val focus = remember { FocusRequester() }
    val editing = state.deadlineEditor != null
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(modifier.fillMaxSize().imePadding().background(colors.bgBase)) {
        Row(Modifier.fillMaxWidth().padding(end = AssisterSpacing.toast), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Назад из поиска" }
                .clickable(enabled = !state.saving, role = Role.Button) {
                    if (editing) onIntent(SearchIntent.CancelDeadline) else onDismiss()
                }, contentAlignment = Alignment.Center) { Text("‹", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary) }
            BasicTextField(state.query, { onIntent(SearchIntent.EditQuery(it)) },
                Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget).background(colors.surfaceRaised, CircleShape)
                    .border(AssisterSizes.Stroke.hairline, colors.accent, CircleShape).padding(horizontal = AssisterSpacing.l)
                    .wrapContentHeight(Alignment.CenterVertically).focusRequester(focus).semantics { contentDescription = "Поиск проектов и карточек" },
                singleLine = true, readOnly = state.saving || editing, textStyle = AssisterTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onIntent(if (state.textCommand != null) SearchIntent.EditTextCommand else SearchIntent.OpenSelection) }),
                decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { if (state.query.isEmpty()) Text("Поиск проектов и карточек", style = AssisterTheme.typography.body, color = colors.textMuted); field() } })
        }
        Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = AssisterSpacing.xl), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            listOf(false to "Активные", true to "С архивом").forEach { (archive, label) ->
                val selected = state.includeArchive == archive
                Box(Modifier.heightIn(min = AssisterSizes.Android.touchTarget).background(if (selected) colors.accent else colors.bgBase, CircleShape)
                    .border(AssisterSizes.Stroke.hairline, if (selected) colors.accent else colors.borderStrong, CircleShape)
                    .selectable(selected, enabled = !state.saving && !editing, role = Role.RadioButton) { if (!selected) onIntent(SearchIntent.ToggleArchive) }
                    .padding(horizontal = AssisterSpacing.l), contentAlignment = Alignment.Center) {
                    Text(label, style = AssisterTheme.typography.body, color = if (selected) colors.onAccent else colors.textPrimary)
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(vertical = AssisterSpacing.s)) {
            when {
                state.textCommand != null -> item(key = "text-command") {
                    Text("${state.textCommand} · Редактировать и продолжить", Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                        .clickable(role = Role.Button) { onIntent(SearchIntent.EditTextCommand) }.padding(AssisterSpacing.xl), style = AssisterTheme.typography.body, color = colors.textPrimary)
                }
                state.failed -> item(key = "error") {
                    Text("Не удалось выполнить поиск. Повторить", Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                        .clickable(role = Role.Button) { onIntent(SearchIntent.Retry) }.padding(AssisterSpacing.xl), style = AssisterTheme.typography.body, color = colors.danger)
                }
                state.loading -> item(key = "loading") { Text("Поиск…", Modifier.padding(AssisterSpacing.xl), style = AssisterTheme.typography.body, color = colors.textSecondary) }
                state.items.isEmpty() && state.query.isNotBlank() -> item(key = "empty") {
                    Text(if (state.archiveHint == null) "Ничего не найдено" else "В текущей выдаче совпадений нет", Modifier.padding(AssisterSpacing.xl), style = AssisterTheme.typography.body, color = colors.textSecondary)
                }
                state.items.isNotEmpty() -> {
                    item(key = "results-title") { Text("РЕЗУЛЬТАТЫ · ${state.items.size}", Modifier.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.columnInset), style = AssisterTheme.typography.meta, color = colors.textSecondary) }
                    items(state.items, key = { "result:${it.id}" }) { item -> AndroidSearchResult(item, item.id == state.selectedId, !state.saving && !editing) { intent ->
                        onIntent(intent)
                        if (intent is SearchIntent.SelectItem) {
                            focusManager.clearFocus()
                            scope.launch { listState.animateScrollToItem(state.items.size + 1) }
                        }
                    } }
                }
            }
            state.deadlineEditor?.let { editor -> item(key = "deadline") { SearchDeadlineField(editor, state.saving, onIntent) } }
            if (!editing && state.commands.isNotEmpty() && state.selectedId != null) {
                item(key = "commands-title") { Text("КОМАНДЫ", Modifier.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s), style = AssisterTheme.typography.meta, color = colors.textSecondary) }
                items(state.commands, key = { "command:${it.command}" }) { command ->
                    Text(command.label, Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                        .clickable(enabled = !state.saving, role = Role.Button) { onIntent(SearchIntent.RunCommand(requireNotNull(state.selectedId), command.command)) }
                        .padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.toast), style = AssisterTheme.typography.body, color = colors.textPrimary)
                }
            }
            state.actionError?.let { error -> item(key = "action-error") { Text(error, Modifier.padding(AssisterSpacing.xl), style = AssisterTheme.typography.caption, color = colors.danger) } }
            state.archiveHint?.let { hint -> item(key = "archive-hint") {
                Text(hint.replace("Нажмите ⌥A, чтобы показать.", "Включите «С архивом», чтобы показать."), Modifier.padding(AssisterSpacing.xl), style = AssisterTheme.typography.caption, color = colors.textSecondary)
            } }
            state.undoNotice?.let { notice -> item(key = "undo") {
                AssisterUndoNotice(notice.message, { onIntent(SearchIntent.Undo(notice.id)) }, Modifier.padding(AssisterSpacing.xl), notice.destination, notice.busy, notice.error)
            } }
        }
    }
}

@Composable
private fun AndroidSearchResult(item: SearchItem, selected: Boolean, enabled: Boolean, onIntent: (SearchIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val title = buildAnnotatedString {
        append(item.title)
        val style = SpanStyle(background = colors.accentHighlight, color = colors.accentText)
        item.titleMatches.forEach { range -> addStyle(style, range.first, range.last + 1) }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.micButton)
        .background(if (selected) colors.surfaceSelected else colors.bgBase), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = AssisterSizes.Android.micButton).clickable(enabled = enabled, role = Role.Button) { onIntent(SearchIntent.OpenItem(item.id)) }
            .padding(start = AssisterSpacing.xl, end = AssisterSpacing.s), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.l), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(item.projectColor?.let { colors.projects.all[it.ordinal] } ?: colors.textMuted, AssisterTheme.shapes.tag))
            Column(Modifier.weight(1f).padding(vertical = AssisterSpacing.s)) {
                Text(title, style = AssisterTheme.typography.body, color = if (item.isDone) colors.textDone else colors.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(item.metadata, style = AssisterTheme.typography.meta, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Команды для ${item.title}" }
            .clickable(enabled = enabled, role = Role.Button) { onIntent(SearchIntent.SelectItem(item.id)) }, contentAlignment = Alignment.Center) {
            Text("⋮", style = AssisterTheme.typography.bodyStrong, color = colors.textSecondary)
        }
    }
}
