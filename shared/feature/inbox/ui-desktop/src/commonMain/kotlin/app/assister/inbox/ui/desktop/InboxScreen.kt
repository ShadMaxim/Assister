package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState
import app.assister.inbox.ui.preview.previewInbox
import app.assister.inbox.ui.preview.previewInboxTriage
import app.assister.board.api.UndoNoticeItem

private object InboxScreenDimens {
    val cardPanel = AssisterSizes.Desktop.cardPanel
    val column = AssisterSizes.Desktop.column
    val spacingXl = AssisterSpacing.xl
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
    BoxWithConstraints(
        modifier = modifier.onPreviewKeyEvent { event ->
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
        },
        content = {
            val showList = triage == null || maxWidth >= InboxScreenDimens.cardPanel + InboxScreenDimens.column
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
                        modifier = (if (showList) Modifier.width(InboxScreenDimens.cardPanel) else Modifier.weight(1f))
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
                    modifier = Modifier.align(Alignment.BottomCenter).padding(InboxScreenDimens.spacingXl),
                )
            }
        },
    )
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
@Preview(name = "Входящие", widthDp = 950, heightDp = 640)
private fun InboxScreen_CardsPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxScreen(previewInbox, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Пустые входящие", widthDp = 950, heightDp = 640)
private fun InboxScreen_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxScreen(InboxUiState(loading = false, openCount = 0), {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Загрузка", widthDp = 950, heightDp = 640)
private fun InboxScreen_LoadingPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxScreen(InboxUiState(), {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Ошибка", widthDp = 950, heightDp = 640)
private fun InboxScreen_ErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxScreen(InboxUiState(loading = false, loadFailed = true), {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Разбор карточки", widthDp = 950, heightDp = 640)
private fun InboxScreen_TriagePreview() {
    AssisterPreview(padding = 0.dp) {
        InboxScreen(previewInbox.copy(triage = previewInboxTriage), {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Отмена переноса", widthDp = 950, heightDp = 640)
private fun InboxScreen_UndoPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxScreen(previewInbox.copy(undoNotice = UndoNoticeItem(1, "Перемещено «Посмотреть доклад»", "Android · Текущая неделя")), {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Добавление", widthDp = 950, heightDp = 640)
private fun InboxScreen_AddingPreview() {
    AssisterPreview(padding = 0.dp) { InboxScreen(previewInbox.copy(draft = "Проверить сборку", adding = true), {}, Modifier.fillMaxSize()) }
}
