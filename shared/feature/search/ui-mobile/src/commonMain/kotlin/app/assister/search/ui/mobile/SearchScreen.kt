package app.assister.search.ui.mobile

import app.assister.search.ui.*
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
import androidx.compose.ui.text.input.ImeAction
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.api.*
import kotlinx.coroutines.launch
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.UndoNoticeItem
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.search.ui.preview.previewSearch
import app.assister.search.ui.preview.previewSearchDeadline
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun SearchScreen(state: SearchUiState, onIntent: (SearchIntent) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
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
                    items(state.items, key = { "result:${it.id}" }) { item -> SearchResult(item, item.id == state.selectedId, !state.saving && !editing) { intent ->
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
private fun SearchScreenPreview(state: SearchUiState) {
    AssisterMobilePreview { SearchScreen(state, {}, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Пустой запрос", widthDp = 412, heightDp = 915)
private fun SearchScreen_IdlePreview() = SearchScreenPreview(SearchUiState())

@Composable
@Preview(name = "Результаты и команды", widthDp = 412, heightDp = 915)
private fun SearchScreen_ResultsPreview() = SearchScreenPreview(previewSearch)

@Composable
@Preview(name = "С архивом", widthDp = 412, heightDp = 915)
private fun SearchScreen_ArchivePreview() = SearchScreenPreview(previewSearch.copy(includeArchive = true, selectedId = null, archiveHint = null))

@Composable
@Preview(name = "Поиск…", widthDp = 412, heightDp = 915)
private fun SearchScreen_LoadingPreview() = SearchScreenPreview(SearchUiState(query = "релиз", loading = true))

@Composable
@Preview(name = "Ошибка поиска", widthDp = 412, heightDp = 915)
private fun SearchScreen_FailedPreview() = SearchScreenPreview(SearchUiState(query = "релиз", failed = true))

@Composable
@Preview(name = "Ничего не найдено", widthDp = 412, heightDp = 915)
private fun SearchScreen_EmptyPreview() = SearchScreenPreview(SearchUiState(query = "квартира"))

@Composable
@Preview(name = "Совпадения только в архиве", widthDp = 412, heightDp = 915)
private fun SearchScreen_ArchiveOnlyPreview() = SearchScreenPreview(previewSearch.copy(items = persistentListOf(), selectedId = null))

@Composable
@Preview(name = "Текстовая команда", widthDp = 412, heightDp = 915)
private fun SearchScreen_TextCommandPreview() = SearchScreenPreview(SearchUiState(query = "> добавить задачу", textCommand = "Добавить задачу"))

@Composable
@Preview(name = "Дедлайн", widthDp = 412, heightDp = 915)
private fun SearchScreen_DeadlinePreview() = SearchScreenPreview(previewSearch.copy(deadlineEditor = previewSearchDeadline))

@Composable
@Preview(name = "Сохранение дедлайна", widthDp = 412, heightDp = 915)
private fun SearchScreen_SavingPreview() = SearchScreenPreview(previewSearch.copy(deadlineEditor = previewSearchDeadline, saving = true))

@Composable
@Preview(name = "Ошибка команды и отмена", widthDp = 412, heightDp = 915)
private fun SearchScreen_ErrorPreview() = SearchScreenPreview(previewSearch.copy(actionError = "Не удалось выполнить команду. Попробуйте ещё раз.", undoNotice = UndoNoticeItem(1, "Карточка перенесена", "Следующая неделя")))
