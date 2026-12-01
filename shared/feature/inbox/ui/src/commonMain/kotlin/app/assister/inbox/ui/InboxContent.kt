package app.assister.inbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxCardItem
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState

@Composable
fun InboxContent(component: InboxComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    InboxScreen(state, component::onIntent, modifier)
}

@Composable
internal fun InboxScreen(state: InboxUiState, onIntent: (InboxIntent) -> Unit, modifier: Modifier = Modifier) {
    val quickFocus = remember { FocusRequester() }
    val listFocus = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val deadlineFocus = remember { FocusRequester() }
    var quickFocused by remember { mutableStateOf(false) }
    var deadlineFocused by remember { mutableStateOf(false) }
    var panelFocused by remember { mutableStateOf(false) }
    var initialFocusSet by remember { mutableStateOf(false) }
    val triage = state.triage
    BoxWithConstraints(modifier.onPreviewKeyEvent { event ->
        when {
            event.type != KeyEventType.KeyDown -> false
            event.isMetaPressed && event.key == Key.Z && !event.isShiftPressed && !event.isAltPressed &&
                !event.isCtrlPressed && !quickFocused && !deadlineFocused -> {
                val notice = state.undoNotice ?: return@onPreviewKeyEvent false
                onIntent(InboxIntent.UndoMove(notice.id))
                true
            }
            event.isMetaPressed || event.isAltPressed || event.isCtrlPressed || event.isShiftPressed -> false
            triage != null && event.key == Key.Escape -> {
                onIntent(InboxIntent.CancelTriage)
                true
            }
            quickFocused && (event.key == Key.Escape || event.key == Key.DirectionDown) -> {
                if (triage == null) {
                    listFocus.requestFocus()
                    if (state.selectedCardId == null) onIntent(InboxIntent.MoveSelection(1))
                } else {
                    panelFocus.requestFocus()
                }
                true
            }
            quickFocused || deadlineFocused -> false
            triage != null && event.key == Key.D -> {
                if (!triage.saving) deadlineFocus.requestFocus()
                true
            }
            else -> {
                val intent = inboxKeyboardIntent(event, state, panelFocused) ?: return@onPreviewKeyEvent false
                onIntent(intent)
                true
            }
        }
    }) {
        val showList = triage == null || maxWidth >= AssisterSizes.Desktop.cardPanel + AssisterSizes.Desktop.column
        Row(Modifier.fillMaxSize()) {
            if (showList) {
                InboxList(
                    state = state,
                    onIntent = onIntent,
                    quickFieldModifier = Modifier.focusRequester(quickFocus).onFocusChanged { quickFocused = it.isFocused },
                    modifier = Modifier.weight(1f).fillMaxHeight().focusRequester(listFocus).focusable(),
                )
            }
            if (triage != null) {
                InboxTriagePanel(
                    triage = triage,
                    onIntent = onIntent,
                    deadlineModifier = Modifier.focusRequester(deadlineFocus).onFocusChanged { deadlineFocused = it.isFocused },
                    onDeadlineDone = { panelFocus.requestFocus() },
                    modifier = (if (showList) Modifier.width(AssisterSizes.Desktop.cardPanel) else Modifier.weight(1f))
                        .fillMaxHeight().focusRequester(panelFocus).onFocusChanged { panelFocused = it.isFocused }.focusable(),
                )
            }
        }
        LaunchedEffect(triage?.cardId) {
            when {
                triage != null -> panelFocus.requestFocus()
                initialFocusSet -> listFocus.requestFocus()
                else -> quickFocus.requestFocus()
            }
            initialFocusSet = true
        }
        state.undoNotice?.let { notice ->
            AssisterUndoNotice(
                message = notice.message,
                destination = notice.destination,
                busy = notice.busy,
                error = notice.error,
                onUndo = { onIntent(InboxIntent.UndoMove(notice.id)) },
                modifier = Modifier.align(Alignment.BottomCenter).padding(AssisterSpacing.xl),
            )
        }
    }
}

private fun inboxKeyboardIntent(event: KeyEvent, state: InboxUiState, panelFocused: Boolean): InboxIntent? {
    if (state.triage != null) {
        return when (event.key) {
            Key.One, Key.NumPad1 -> InboxIntent.ChooseProjectByNumber(1)
            Key.Two, Key.NumPad2 -> InboxIntent.ChooseProjectByNumber(2)
            Key.Three, Key.NumPad3 -> InboxIntent.ChooseProjectByNumber(3)
            Key.Four, Key.NumPad4 -> InboxIntent.ChooseProjectByNumber(4)
            Key.Five, Key.NumPad5 -> InboxIntent.ChooseProjectByNumber(5)
            Key.Enter, Key.NumPadEnter -> InboxIntent.MoveToProject.takeIf { panelFocused }
            else -> null
        }
    }
    return when (event.key) {
        Key.J, Key.DirectionDown -> InboxIntent.MoveSelection(1)
        Key.K, Key.DirectionUp -> InboxIntent.MoveSelection(-1)
        Key.M -> state.selectedCardId?.let { InboxIntent.OpenTriage() }
        Key.X -> state.cards.firstOrNull { it.id == state.selectedCardId }?.let { InboxIntent.SetDone(it.id, !it.isDone) }
        else -> null
    }
}

@Composable
private fun InboxList(
    state: InboxUiState,
    onIntent: (InboxIntent) -> Unit,
    quickFieldModifier: Modifier,
    modifier: Modifier,
) {
    val typography = AssisterTheme.typography
    val colors = AssisterTheme.colors
    val listState = rememberLazyListState()
    val selectedIndex = state.cards.indexOfFirst { it.id == state.selectedCardId }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == selectedIndex }) {
            listState.scrollToItem(selectedIndex)
        }
    }
    Column(
        modifier.padding(horizontal = AssisterSpacing.xxl).padding(top = AssisterSpacing.l, bottom = AssisterSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xl),
    ) {
        InboxQuickField(state, onIntent, quickFieldModifier)
        if (state.addFailed) {
            Text("Не удалось записать задачу. Нажмите Enter, чтобы повторить.", style = typography.body, color = colors.danger)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.toast),
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xxs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Входящие", style = typography.screenTitle, color = colors.textPrimary)
            state.openCount?.let { openCount ->
                val archive = if (state.doneCount > 0) {
                    state.weekNumber?.let { " · в архив входящих при закрытии W$it" }.orEmpty()
                } else {
                    ""
                }
                Text("$openCount открыто · ${state.doneCount} выполнено$archive", style = typography.meta, color = colors.textMuted)
            }
        }
        if (state.loading) AssisterStateMessage("Загрузка входящих…")
        if (state.loadFailed) AssisterStateMessage("Не удалось загрузить входящие", onRetry = { onIntent(InboxIntent.Retry) })
        if (state.openCount == 0 && state.doneCount == 0 && !state.loadFailed) {
            AssisterStateMessage("Во входящих пока нет задач")
        }
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xxs)) {
            items(state.cards, key = InboxCardItem::id) { card ->
                InboxCardRow(
                    card = card,
                    isSelected = card.id == state.selectedCardId,
                    canOpen = state.triage?.saving != true,
                    onOpen = { onIntent(InboxIntent.OpenTriage(card.id)) },
                    onCheckedChange = { done -> onIntent(InboxIntent.SetDone(card.id, done)) },
                )
            }
        }
    }
}

@Composable
private fun InboxQuickField(state: InboxUiState, onIntent: (InboxIntent) -> Unit, modifier: Modifier) {
    val colors = AssisterTheme.colors
    val shapes = AssisterTheme.shapes
    val typography = AssisterTheme.typography
    AssisterTextField(
        value = state.draft,
        onValueChange = { onIntent(InboxIntent.EditDraft(it)) },
        placeholder = "Записать во входящие — без проекта и колонки",
        onSubmit = { onIntent(InboxIntent.Submit) },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "Новая задача во входящие" },
        readOnly = state.adding,
        decoration = { field ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Desktop.commandBar)
                    .background(colors.surfaceRaised, shapes.panel)
                    .border(AssisterSizes.Stroke.hairline, colors.borderStrong, shapes.panel)
                    .padding(start = AssisterSpacing.l, end = AssisterSpacing.s),
                horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("+", Modifier.clearAndSetSemantics {}, style = typography.screenTitle, color = colors.textMuted)
                Column(Modifier.weight(1f)) { field() }
                if (state.adding) {
                    Text("Сохранение…", style = typography.meta, color = colors.textMuted)
                } else {
                    Text(
                        "↵",
                        Modifier.clearAndSetSemantics {}
                            .border(AssisterSizes.Stroke.hairline, colors.borderStrong, shapes.tag)
                            .padding(horizontal = AssisterSpacing.columnInset, vertical = AssisterSizes.Stroke.hairline),
                        style = typography.label,
                        color = colors.textMuted,
                    )
                }
            }
        },
    )
}

@Composable
private fun InboxCardRow(
    card: InboxCardItem,
    isSelected: Boolean,
    canOpen: Boolean,
    onOpen: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shape = AssisterTheme.shapes.card
    Row(
        Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Desktop.inboxRow)
            .background(if (isSelected) colors.surfaceSelected else colors.surfaceRaised, shape)
            .border(AssisterSizes.Stroke.hairline, if (isSelected) colors.accent else colors.borderDefault, shape)
            .semantics { selected = isSelected }
            .clickable(enabled = canOpen, onClickLabel = "Разобрать задачу", onClick = onOpen)
            .padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssisterCheckbox(
            checked = card.isDone,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = card.title },
            enabled = !card.statusSaving && (canOpen || !isSelected),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xxs)) {
            Text(
                card.title,
                style = typography.body,
                color = if (card.isDone) colors.textDone else colors.textPrimary,
                textDecoration = if (card.isDone) TextDecoration.LineThrough else null,
            )
            Text(card.metadata, style = typography.meta, color = colors.textMuted)
            if (card.statusFailed) {
                Text("Не удалось изменить статус", style = typography.caption, color = colors.danger)
            }
        }
        if (isSelected) Text("M — разобрать", style = typography.meta, color = colors.accent)
    }
}
