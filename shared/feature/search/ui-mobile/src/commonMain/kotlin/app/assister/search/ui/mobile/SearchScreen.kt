package app.assister.search.ui.mobile

import app.assister.search.ui.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.api.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.UndoNoticeItem
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.search.ui.preview.previewSearch
import app.assister.search.ui.preview.previewSearchDeadline
import kotlinx.collections.immutable.persistentListOf

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SearchScreen(state: SearchUiState, onIntent: (SearchIntent) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val focus = remember { FocusRequester() }
    var queryFocused by remember { mutableStateOf(false) }
    val editing = state.deadlineEditor != null
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    var sheetId by rememberSaveable { mutableStateOf<String?>(null) }
    fun dismissSheet() { if (!state.saving) { if (editing) onIntent(SearchIntent.CancelDeadline) else sheetId = null } }
    BackHandler(enabled = sheetId != null) { dismissSheet() }
    LaunchedEffect(state.items, state.loading, sheetId) {
        if (!state.loading && sheetId != null && state.items.none { it.id == sheetId }) sheetId = null
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(modifier.fillMaxSize().imePadding().background(colors.bgBase)) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = AssisterSpacing.s, end = AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Назад из поиска" }
                    .clickable(enabled = !state.saving, role = Role.Button) {
                        if (sheetId != null) dismissSheet() else if (editing) onIntent(SearchIntent.CancelDeadline) else onDismiss()
                    },
                contentAlignment = Alignment.Center,
                content = { Text("‹", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary) },
            )
            Column(Modifier.weight(1f)) {
                Text("Поиск", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
                Text(
                    text = if (state.projectScoped) state.projectName ?: "Текущий проект" else "Все проекты",
                    style = AssisterTheme.typography.caption,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        BasicTextField(
            value = state.query,
            onValueChange = { onIntent(SearchIntent.EditQuery(it)) },
            modifier = Modifier.fillMaxWidth().padding(start = AssisterSpacing.xl, end = AssisterSpacing.xl, top = AssisterSpacing.l)
                .heightIn(min = AssisterSizes.Android.touchTarget).background(colors.surfaceRaised, AssisterTheme.shapes.control)
                .border(AssisterSizes.Stroke.hairline, if (queryFocused) colors.accent else colors.controlBorder, AssisterTheme.shapes.control)
                .padding(horizontal = AssisterSpacing.l).wrapContentHeight(Alignment.CenterVertically).focusRequester(focus).onFocusChanged { queryFocused = it.isFocused }
                .semantics { contentDescription = if (state.projectScoped) "Поиск в проекте" else "Поиск проектов и карточек" },
            singleLine = true,
            readOnly = state.saving || editing,
            textStyle = AssisterTheme.typography.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onIntent(if (state.textCommand != null) SearchIntent.EditTextCommand else SearchIntent.OpenSelection) }),
            decorationBox = { field -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                Text("⌕", style = AssisterTheme.typography.screenTitle, color = colors.textMuted)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.query.isEmpty()) Text(if (state.projectScoped) "Найти карточку" else "Поиск проектов и карточек", style = AssisterTheme.typography.body, color = colors.textMuted)
                    field()
                }
            } },
        )
        Row(Modifier.fillMaxWidth().padding(start = AssisterSpacing.xl, end = AssisterSpacing.xl, top = AssisterSpacing.s), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            listOf(false to "Активные", true to "Архив").forEach { (archive, label) ->
                val selected = if (archive) state.includeArchive else state.includeActive
                Box(
                    modifier = Modifier.heightIn(min = AssisterSizes.Android.touchTarget).background(if (selected) colors.chipSelected else colors.bgBase, CircleShape)
                        .border(AssisterSizes.Stroke.hairline, if (selected) colors.chipSelectedBorder else colors.borderStrong, CircleShape)
                        .toggleable(selected, enabled = !state.saving && !editing, role = Role.Checkbox) { onIntent(if (archive) SearchIntent.ToggleArchive else SearchIntent.ToggleActive) }
                        .padding(horizontal = AssisterSpacing.l),
                    contentAlignment = Alignment.Center,
                    content = {
                    Text(if (selected) "$label  ✓" else label, style = AssisterTheme.typography.body, color = colors.textPrimary)
                },
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        if (state.query.isBlank() && !state.loading && !state.failed) Column(Modifier.align(Alignment.Center).padding(AssisterSpacing.xxl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
            Text("⌕", style = AssisterTheme.typography.screenTitle, color = colors.textMuted)
            Text(if (!state.includeActive && !state.includeArchive) "Выберите область поиска" else if (state.projectScoped) "Найдите нужную карточку" else "Найдите проект или карточку", style = AssisterTheme.typography.bodyStrong, color = colors.textSecondary)
            Text(if (!state.includeActive && !state.includeArchive) "Включите активные карточки или архив" else "Введите название или часть описания", style = AssisterTheme.typography.caption, color = colors.textMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(vertical = AssisterSpacing.s)) {
            when {
                state.textCommand != null -> item(key = "text-command") {
                    Text(
                        text = "${state.textCommand} · Редактировать и продолжить",
                        modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                            .clickable(role = Role.Button) { onIntent(SearchIntent.EditTextCommand) }.padding(AssisterSpacing.xl),
                        style = AssisterTheme.typography.body,
                        color = colors.textPrimary,
                    )
                }
                state.failed -> item(key = "error") {
                    Text(
                        text = "Не удалось выполнить поиск. Повторить",
                        modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                            .clickable(role = Role.Button) { onIntent(SearchIntent.Retry) }.padding(AssisterSpacing.xl),
                        style = AssisterTheme.typography.body,
                        color = colors.danger,
                    )
                }
                state.loading -> item(key = "loading") { Text("Поиск…", Modifier.padding(AssisterSpacing.xl), style = AssisterTheme.typography.body, color = colors.textSecondary) }
                state.items.isEmpty() && state.query.isNotBlank() -> item(key = "empty") {
                    Text(if (!state.includeActive && !state.includeArchive) "Выберите активные карточки или архив" else if (state.archiveHint == null) "Ничего не найдено" else "В текущей выдаче совпадений нет", Modifier.padding(AssisterSpacing.xl), style = AssisterTheme.typography.body, color = colors.textSecondary)
                }
                state.items.isNotEmpty() -> {
                    item(key = "results-title") { Text("РЕЗУЛЬТАТЫ · ${state.items.size}", Modifier.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.columnInset), style = AssisterTheme.typography.meta, color = colors.textSecondary) }
                    items(state.items, key = { "result:${it.id}" }) { item -> SearchResult(item, item.id == state.selectedId, !state.saving && !editing) { intent ->
                        onIntent(intent)
                        if (intent is SearchIntent.SelectItem) {
                            focusManager.clearFocus()
                            sheetId = intent.id
                        }
                    } }
                }
            }
            state.actionError?.let { error -> item(key = "action-error") { Text(error, Modifier.padding(AssisterSpacing.xl), style = AssisterTheme.typography.caption, color = colors.danger) } }
            state.archiveHint?.let { hint -> item(key = "archive-hint") {
                Text(hint.replace("Нажмите ⌥A, чтобы показать.", "Включите «Архив», чтобы показать."), Modifier.padding(AssisterSpacing.xl), style = AssisterTheme.typography.caption, color = colors.textSecondary)
            } }
            state.undoNotice?.let { notice -> item(key = "undo") {
                AssisterUndoNotice(notice.message, { onIntent(SearchIntent.Undo(notice.id)) }, Modifier.padding(AssisterSpacing.xl), notice.destination, notice.busy, notice.error)
            } }
        }
        }
    }
    val selectedItem = state.items.firstOrNull { it.id == sheetId }
    AnimatedVisibility(
        visible = sheetId != null && selectedItem != null,
        enter = fadeIn(),
        exit = fadeOut(),
        content = {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(colors.scrim)
                .semantics { contentDescription = "Закрыть команды" }
                .clickable(enabled = !state.saving, role = Role.Button) { dismissSheet() })
            androidx.compose.animation.AnimatedVisibility(
                visible = sheetId != null && selectedItem != null,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                content = {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight).clip(AssisterTheme.shapes.sheet)
                            .background(colors.surfaceRaised).border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.sheet)
                            .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(AssisterSpacing.xl)
                            .semantics { paneTitle = "Команды результата" },
                        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
                        content = {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Действия", style = AssisterTheme.typography.bodyStrong, color = colors.textPrimary)
                                Text(selectedItem?.title.orEmpty(), style = AssisterTheme.typography.caption, color = colors.textSecondary)
                            }
                            Box(
                                modifier = Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Закрыть команды" }
                                    .clickable(enabled = !state.saving, role = Role.Button) { dismissSheet() },
                                contentAlignment = Alignment.Center,
                                content = {
                                Text("×", style = AssisterTheme.typography.screenTitle, color = colors.textSecondary)
                            },
                            )
                        }
                        val editor = state.deadlineEditor
                        if (editor != null) SearchDeadlineField(editor, state.saving, onIntent)
                        else if (state.selectedId == sheetId) state.commands.forEach { command ->
                            Text(
                                text = command.label,
                                modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                                    .clickable(enabled = !state.saving, role = Role.Button) {
                                        val id = sheetId ?: return@clickable
                                        onIntent(SearchIntent.RunCommand(id, command.command))
                                        if (command.command != SearchCommand.EditDeadline) sheetId = null
                                    }.wrapContentHeight(Alignment.CenterVertically).padding(horizontal = AssisterSpacing.s),
                                style = AssisterTheme.typography.body,
                                color = colors.textPrimary,
                            )
                        }
                    },
                    )
                },
            )
        }
    },
    )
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
