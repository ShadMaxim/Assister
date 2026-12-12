package app.assister.search.ui.desktop

import app.assister.search.ui.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.search.api.SearchCommand
import app.assister.search.api.SearchIntent
import app.assister.search.api.SearchUiState
import app.assister.search.ui.preview.previewArchivedSearchItem
import app.assister.search.ui.preview.previewSearch
import app.assister.search.ui.preview.previewSearchItem
import kotlinx.collections.immutable.persistentListOf
import app.assister.search.ui.preview.previewSearchDeadline
import app.assister.board.api.UndoNoticeItem

private object SearchScreenDimens {
    val searchWidth = AssisterSizes.Desktop.searchWidth
    val searchHeight = AssisterSizes.Desktop.searchHeight
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val searchHeader = AssisterSizes.Desktop.searchHeader
    val spacingXl = AssisterSpacing.xl
    val spacingM = AssisterSpacing.m
    val searchIcon = AssisterSizes.Desktop.searchIcon
    val controlStroke = AssisterSizes.Stroke.control
    val searchToggle = AssisterSizes.Desktop.searchToggle
    val spacingS = AssisterSpacing.s
    val spacingXs = AssisterSpacing.xs
    val spacingXxs = AssisterSpacing.xxs
    val searchFooter = AssisterSizes.Desktop.searchFooter
}

@Composable
internal fun SearchScreen(state: SearchUiState, onIntent: (SearchIntent) -> Unit, onDismiss: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shape = AssisterTheme.shapes.dialog
    val queryFocus = remember { FocusRequester() }
    val commandFocus = remember { SearchCommand.entries.associateWith { FocusRequester() } }
    val archiveFocus = remember { FocusRequester() }
    var queryFocused by remember { mutableStateOf(false) }
    var focusedCommand by remember { mutableStateOf<SearchCommand?>(null) }
    var previousCommand by remember { mutableStateOf<SearchCommand?>(null) }
    var archiveFocused by remember { mutableStateOf(false) }
    val commands = state.commands
    val editing = state.deadlineEditor != null
    fun runCommand(command: SearchCommand) {
        state.selectedId?.let { onIntent(SearchIntent.RunCommand(it, command)) }
    }
    fun shiftFocus(reverse: Boolean): Boolean {
        if (commands.isEmpty() || editing) return false
        val index = commands.indexOfFirst { it.command == focusedCommand }
        val next = when {
            index >= 0 -> commands.getOrNull(index + if (reverse) -1 else 1)?.let { commandFocus.getValue(it.command) }
                ?: if (reverse) queryFocus else archiveFocus
            archiveFocused -> if (reverse) commandFocus.getValue(commands.last().command) else queryFocus
            else -> if (reverse) archiveFocus else commandFocus.getValue(commands.first().command)
        }
        return next.requestFocus()
    }
    Column(
        modifier = Modifier.width(SearchScreenDimens.searchWidth).height(SearchScreenDimens.searchHeight)
            .clip(shape).background(colors.surfaceRaised).border(SearchScreenDimens.hairlineStroke, colors.borderDefault, shape)
            .semantics { paneTitle = "Поиск" }
            .onPreviewKeyEvent { event ->
                searchShortcut(event, state, queryFocused, focusedCommand, onIntent, onDismiss, ::shiftFocus) { offset ->
                    val index = commands.indexOfFirst { it.command == focusedCommand }
                    if (index >= 0) commandFocus.getValue(commands[(index + offset).coerceIn(commands.indices)].command).requestFocus()
                }
            },
        content = {
            Row(
                modifier = Modifier.fillMaxWidth().height(SearchScreenDimens.searchHeader).padding(horizontal = SearchScreenDimens.spacingXl),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SearchScreenDimens.spacingM),
                content = {
                    val iconColor = colors.textMuted
                    Canvas(Modifier.size(SearchScreenDimens.searchIcon)) {
                        val stroke = SearchScreenDimens.controlStroke.toPx()
                        drawCircle(iconColor, radius = size.minDimension * .29f, center = Offset(size.width * .42f, size.height * .42f), style = Stroke(stroke))
                        drawLine(iconColor, Offset(size.width * .63f, size.height * .63f), Offset(size.width * .87f, size.height * .87f), stroke, StrokeCap.Round)
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = { onIntent(SearchIntent.EditQuery(it)) },
                        modifier = Modifier.weight(1f).focusRequester(queryFocus).onFocusChanged {
                            queryFocused = it.isFocused
                            if (it.isFocused) previousCommand = null
                        }
                            .semantics { contentDescription = if (state.projectScoped) "Поиск в проекте" else "Поиск проектов и карточек" },
                        singleLine = true,
                        readOnly = state.saving || editing,
                        textStyle = typography.searchInput.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        decorationBox = { field ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (state.query.isEmpty()) Text(if (state.projectScoped) "Поиск в проекте" else "Поиск проектов и карточек", style = typography.searchInput, color = colors.textMuted)
                                field()
                            }
                        },
                    )
                    Row(
                        modifier = Modifier.height(SearchScreenDimens.searchToggle)
                            .focusRequester(archiveFocus).onFocusChanged {
                                archiveFocused = it.isFocused
                                if (it.isFocused) previousCommand = null
                            }
                            .clip(AssisterTheme.shapes.item)
                            .background(if (state.includeArchive) colors.accentHighlight else colors.surfaceRaised)
                            .border(SearchScreenDimens.hairlineStroke, if (archiveFocused) colors.accent else colors.borderDefault, AssisterTheme.shapes.item)
                            .toggleable(state.includeArchive, enabled = !state.saving && !editing, role = Role.Checkbox) { onIntent(SearchIntent.ToggleArchive) }
                            .padding(horizontal = SearchScreenDimens.spacingS),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SearchScreenDimens.spacingXs),
                        content = {
                            val color = if (state.includeArchive) colors.accentText else colors.textMuted
                            Text("в архиве", style = typography.caption, color = color)
                            Text("⌥A", style = typography.meta, color = color)
                        },
                    )
                },
            )
            HorizontalDivider(thickness = SearchScreenDimens.hairlineStroke, color = colors.borderDefault)
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(SearchScreenDimens.spacingS),
                verticalArrangement = Arrangement.spacedBy(SearchScreenDimens.spacingM),
                content = {
                    when {
                        state.textCommand != null -> Column(Modifier.clickable(role = Role.Button) { onIntent(SearchIntent.EditTextCommand) }.padding(SearchScreenDimens.spacingS)) {
                            Text(state.textCommand.orEmpty(), style = typography.body, color = colors.textPrimary)
                            Text("Редактировать и продолжить ↵", style = typography.caption, color = colors.textMuted)
                        }
                        state.failed -> Text(
                            text = "Не удалось выполнить поиск. Повторить",
                            modifier = Modifier.clickable(role = Role.Button) { onIntent(SearchIntent.Retry) }.padding(SearchScreenDimens.spacingS),
                            style = typography.body,
                            color = colors.danger,
                        )
                        state.loading -> Text("Поиск…", Modifier.padding(SearchScreenDimens.spacingS), style = typography.body, color = colors.textMuted)
                        state.items.isEmpty() && state.query.isNotBlank() -> Text(
                            text = if (state.archiveHint == null) "Ничего не найдено" else "В текущей выдаче совпадений нет",
                            modifier = Modifier.padding(SearchScreenDimens.spacingS),
                            style = typography.body,
                            color = colors.textMuted,
                        )
                        state.items.isNotEmpty() -> SearchResults(state, onIntent, Modifier.weight(1f, fill = false))
                    }
                    val editor = state.deadlineEditor
                    if (editor != null) {
                        SearchDeadlineField(editor, state.saving, onIntent)
                    } else if (commands.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(SearchScreenDimens.spacingXxs)) {
                            SearchSectionTitle("КОМАНДЫ")
                            commands.forEach { item ->
                                key(item.command) {
                                    SearchCommandRow(
                                        item = item,
                                        focused = focusedCommand == item.command,
                                        saving = state.saving,
                                        modifier = Modifier.focusRequester(commandFocus.getValue(item.command)).onFocusChanged {
                                            if (it.isFocused) {
                                                focusedCommand = item.command
                                                previousCommand = item.command
                                            } else if (focusedCommand == item.command) {
                                                focusedCommand = null
                                            }
                                        },
                                        onClick = { runCommand(item.command) },
                                    )
                                }
                            }
                        }
                    }
                    state.actionError?.let {
                        Text(it, Modifier.padding(horizontal = SearchScreenDimens.spacingS), style = typography.caption, color = colors.danger)
                    }
                    state.archiveHint?.let { SearchArchiveHint(it) }
                    state.undoNotice?.let { notice ->
                        AssisterUndoNotice(
                            notice.message, { onIntent(SearchIntent.Undo(notice.id)) }, destination = notice.destination, busy = notice.busy,
                        )
                    }
                },
            )
            HorizontalDivider(thickness = SearchScreenDimens.hairlineStroke, color = colors.borderDefault)
            Row(
                modifier = Modifier.fillMaxWidth().height(SearchScreenDimens.searchFooter).padding(horizontal = SearchScreenDimens.spacingXl),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SearchScreenDimens.spacingXl),
                content = {
                    Text("↑↓ — выбор", style = typography.meta, color = colors.textMuted)
                    Text(if (state.textCommand != null) "↵ — редактировать" else if (focusedCommand == null) "↵ — открыть" else "↵ — выполнить", style = typography.meta, color = colors.textMuted)
                    Text("⇥ — команды", style = typography.meta, color = colors.textMuted)
                    Spacer(Modifier.weight(1f))
                    Text(if (editing) "Esc — отменить" else "Esc — закрыть", style = typography.meta, color = colors.textMuted)
                },
            )
        },
    )
    LaunchedEffect(state.includeArchive) { queryFocus.requestFocus() }
    LaunchedEffect(editing, commands) {
        if (!editing && focusedCommand == null && !queryFocused && !archiveFocused) {
            val command = previousCommand?.let { last -> commands.firstOrNull { it.command == last } ?: commands.lastOrNull() }
            if (command == null) queryFocus.requestFocus() else commandFocus.getValue(command.command).requestFocus()
        }
    }
}

private fun searchShortcut(
    event: KeyEvent,
    state: SearchUiState,
    queryFocused: Boolean,
    focusedCommand: SearchCommand?,
    onIntent: (SearchIntent) -> Unit,
    onDismiss: () -> Unit,
    onTab: (reverse: Boolean) -> Boolean,
    moveCommandFocus: (offset: Int) -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val editing = state.deadlineEditor != null
    if (event.isCtrlPressed) return false
    if (event.isMetaPressed) {
        val notice = state.undoNotice
        val undo = event.key == Key.Z && !event.isAltPressed && !event.isShiftPressed &&
            !queryFocused && notice != null && !notice.busy
        if (undo) onIntent(SearchIntent.Undo(requireNotNull(notice).id))
        return undo
    }
    if (event.isAltPressed) {
        if (event.key != Key.A || event.isShiftPressed || editing || state.saving) return false
        onIntent(SearchIntent.ToggleArchive)
        return true
    }
    if (event.key == Key.Escape && !event.isShiftPressed) {
        if (!state.saving) {
            if (editing) onIntent(SearchIntent.CancelDeadline) else onDismiss()
        }
        return true
    }
    if (editing) return false
    if (event.key == Key.Tab) return onTab(event.isShiftPressed)

    fun run(command: SearchCommand): Boolean {
        val id = state.selectedId ?: return false
        if (state.commands.none { it.command == command }) return false
        if (!state.saving) onIntent(SearchIntent.RunCommand(id, command))
        return true
    }
    if (event.isShiftPressed) {
        return focusedCommand != null && event.key == Key.DirectionRight && run(SearchCommand.MoveNext)
    }
    return when (event.key) {
        Key.DirectionUp, Key.DirectionDown -> {
            val offset = if (event.key == Key.DirectionUp) -1 else 1
            if (focusedCommand != null) moveCommandFocus(offset) else onIntent(SearchIntent.MoveSelection(offset))
            true
        }
        Key.Enter, Key.NumPadEnter -> when {
            focusedCommand != null -> run(focusedCommand)
            queryFocused -> { onIntent(if (state.textCommand != null) SearchIntent.EditTextCommand else SearchIntent.OpenSelection); true }
            else -> false
        }
        Key.X -> focusedCommand != null && run(SearchCommand.ToggleDone)
        Key.D -> focusedCommand != null && run(SearchCommand.EditDeadline)
        else -> false
    }
}

@Composable
@Preview(name = "Результаты и команды", widthDp = 720, heightDp = 560)
private fun SearchScreen_QueryPreview() {
    AssisterPreview(padding = 0.dp) {
        SearchScreen(previewSearch, {}, {})
    }
}

@Composable
@Preview(name = "Редактор дедлайна", widthDp = 720, heightDp = 560)
private fun SearchScreen_DeadlinePreview() {
    AssisterPreview(padding = 0.dp) {
        SearchScreen(previewSearch.copy(deadlineEditor = previewSearchDeadline), {}, {})
    }
}

@Composable
@Preview(name = "Архив включён", widthDp = 720, heightDp = 560)
private fun SearchScreen_ArchivePreview() {
    AssisterPreview(padding = 0.dp) {
        SearchScreen(
            state = previewSearch.copy(
                includeArchive = true,
                archiveHint = null,
                items = persistentListOf(previewSearchItem, previewArchivedSearchItem),
            ),
            onIntent = {},
            onDismiss = {},
        )
    }
}

@Composable
@Preview(name = "Нет совпадений", widthDp = 720, heightDp = 560)
private fun SearchScreen_NoMatchesPreview() {
    AssisterPreview(padding = 0.dp) {
        SearchScreen(SearchUiState(query = "релиз"), {}, {})
    }
}

@Composable
@Preview(name = "Поиск", widthDp = 720, heightDp = 560)
private fun SearchScreen_LoadingPreview() {
    AssisterPreview(padding = 0.dp) {
        SearchScreen(SearchUiState(query = "релиз", loading = true), {}, {})
    }
}

@Composable
@Preview(name = "Ошибка поиска", widthDp = 720, heightDp = 560)
private fun SearchScreen_ErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        SearchScreen(SearchUiState(query = "релиз", failed = true), {}, {})
    }
}

@Composable
@Preview(name = "Пустой запрос", widthDp = 720, heightDp = 560)
private fun SearchScreen_IdlePreview() {
    AssisterPreview(padding = 0.dp) { SearchScreen(SearchUiState(), {}, {}) }
}

@Composable
@Preview(name = "Текстовая команда", widthDp = 720, heightDp = 560)
private fun SearchScreen_TextCommandPreview() {
    AssisterPreview(padding = 0.dp) { SearchScreen(SearchUiState(query = "> добавить задачу", textCommand = "Добавить задачу"), {}, {}) }
}

@Composable
@Preview(name = "Сохранение дедлайна", widthDp = 720, heightDp = 560)
private fun SearchScreen_SavingPreview() {
    AssisterPreview(padding = 0.dp) { SearchScreen(previewSearch.copy(deadlineEditor = previewSearchDeadline, saving = true), {}, {}) }
}

@Composable
@Preview(name = "Ошибка команды и отмена", widthDp = 720, heightDp = 560)
private fun SearchScreen_ActionErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        SearchScreen(previewSearch.copy(actionError = "Не удалось выполнить команду.", undoNotice = UndoNoticeItem(1, "Перенесено «Подготовить релиз»", "Следующая неделя")), {}, {})
    }
}
