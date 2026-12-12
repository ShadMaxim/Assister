package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.ui.preview.previewBoardState
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import app.assister.board.api.UndoNoticeItem

private object BoardScreenDimens {
    val cardPanel = AssisterSizes.Desktop.cardPanel
    val spacingXl = AssisterSpacing.xl
}

@Composable
internal fun BoardScreen(
    state: BoardUiState,
    onIntent: (BoardIntent) -> Unit,
    modifier: Modifier = Modifier,
    onCommentVoice: ((String, (String) -> Unit) -> Unit)? = null,
) {
    val colors = AssisterTheme.colors
    val boardStates = rememberSaveableStateHolder()
    val panelStates = rememberSaveableStateHolder()
    val boardFocus = remember { FocusRequester() }
    val selectedCard = (state as? BoardUiState.Content)?.selectedCard
    val undoNotice = (state as? BoardUiState.Content)?.undoNotice
    LaunchedEffect(undoNotice?.id, undoNotice?.busy, undoNotice?.error) {
        if (undoNotice != null && !undoNotice.busy) { delay(8_000); onIntent(BoardIntent.DismissUndo(undoNotice.id)) }
    }
    var deadlineRequestCardId by remember { mutableStateOf<String?>(null) }
    var commentRequestCardId by remember { mutableStateOf<String?>(null) }
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(selectedCard?.id) {
        if (wasOpen && selectedCard == null && (state as? BoardUiState.Content)?.board != null) boardFocus.requestFocus()
        if (selectedCard == null) { deadlineRequestCardId = null; commentRequestCardId = null }
        wasOpen = selectedCard != null
    }
    Box(
        modifier = modifier.background(colors.bgBase).onKeyEvent { event ->
            if (selectedCard != null && !selectedCard.titleSaving && !selectedCard.descriptionSaving && event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                onIntent(BoardIntent.CloseCard); true
            } else false
        },
        content = {
            when (state) {
                BoardUiState.Loading -> AssisterStateMessage("Загрузка проектов…", Modifier.align(Alignment.Center))
                BoardUiState.ProjectsError -> AssisterStateMessage("Не удалось загрузить проекты", Modifier.align(Alignment.Center)) {
                    onIntent(BoardIntent.RetryProjects)
                }
                is BoardUiState.Content -> {
                    val board = state.board
                    if (board == null) {
                        val message = when {
                            state.boardError -> "Не удалось загрузить доску"
                            state.boardLoading -> "Загрузка доски…"
                            state.projects.isEmpty() -> "Создайте первый проект в панели слева"
                            else -> "Проект недоступен"
                        }
                        AssisterStateMessage(
                            message = message,
                            modifier = Modifier.align(Alignment.Center),
                            onRetry = if (state.boardError) ({ onIntent(BoardIntent.RetryBoard) }) else null,
                        )
                    } else {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val panelWidth = minOf(BoardScreenDimens.cardPanel, maxWidth * 0.6f)
                            Row(Modifier.fillMaxSize()) {
                                Column(Modifier.weight(1f).fillMaxHeight()) {
                                    if (state.boardError) AssisterStateMessage("Не удалось обновить доску. Показаны последние данные.", onRetry = { onIntent(BoardIntent.RetryBoard) })
                                    if (state.boardLoading) AssisterStateMessage("Обновление доски…")
                                    boardStates.SaveableStateProvider(board.projectId) {
                                        BoardArea(board = board, weekLabel = state.weekLabel, timeUntilClose = state.timeUntilClose, onIntent = onIntent, renaming = state.renamingColumnIds, renameFailures = state.renameFailedColumnIds, deleting = state.deletingColumnIds, deleteFailures = state.deleteFailedColumnIds, moving = state.movingColumnIds, moveFailures = state.moveFailedColumnIds, movingCards = state.movingCardIds, cardMoveFailures = state.moveFailedCardIds, hideCompleted = state.hideCompleted, filterBusy = state.filterBusy, filterError = state.filterError, selectedCardId = selectedCard?.id, boardFocus = boardFocus, undoNotice = undoNotice, onEditDeadline = { id -> deadlineRequestCardId = id; commentRequestCardId = null; onIntent(BoardIntent.OpenCard(id)) }, onComment = { id -> commentRequestCardId = id; deadlineRequestCardId = null; onIntent(BoardIntent.OpenCard(id)) }, modifier = Modifier.weight(1f).fillMaxWidth())
                                    }
                                }
                                if (selectedCard != null) {
                                    val nextColumn = board.columns.indexOfFirst { it.id == selectedCard.columnId }
                                        .takeIf { it >= 0 }?.let { board.columns.getOrNull(it + 1) }
                                    panelStates.SaveableStateProvider(selectedCard.id) {
                                    CardDetailsPanel(
                                        card = selectedCard,
                                        onClose = { onIntent(BoardIntent.CloseCard) },
                                        onDeadline = { onIntent(BoardIntent.SetCardDeadline(selectedCard.id, it)) },
                                        onTitle = { onIntent(BoardIntent.SetCardTitle(selectedCard.id, it)) },
                                        onDescription = { onIntent(BoardIntent.SetCardDescription(selectedCard.id, it)) },
                                        onChecklistIntent = onIntent,
                                        undoNotice = undoNotice,
                                        autoEditDeadline = deadlineRequestCardId == selectedCard.id,
                                        autoComment = commentRequestCardId == selectedCard.id,
                                        modifier = Modifier.width(panelWidth)
                                        .onKeyEvent { event ->
                                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight &&
                                                event.isShiftPressed && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed &&
                                                selectedCard.id !in state.movingCardIds && nextColumn != null) {
                                                onIntent(BoardIntent.MoveCard(selectedCard.id, nextColumn.id, null)); true
                                            } else false
                                        },
                                        onCommentVoice = onCommentVoice,
                                    )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (undoNotice != null) {
                AssisterUndoNotice(
                    message = undoNotice.message,
                    onUndo = { onIntent(BoardIntent.Undo(undoNotice.id)) },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(BoardScreenDimens.spacingXl),
                    destination = undoNotice.destination,
                    busy = undoNotice.busy,
                    error = undoNotice.error,
                )
            }
        },
    )
}

@Composable
@Preview(name = "Доска проекта", widthDp = 1100, heightDp = 770)
private fun BoardScreen_BoardPreview() {
    AssisterPreview(padding = 0.dp) {
        BoardScreen(previewBoardState, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Открытая карточка", widthDp = 1100, heightDp = 770)
private fun BoardScreen_CardPreview() {
    AssisterPreview(padding = 0.dp) {
        BoardScreen(previewBoardState.copy(selectedCard = previewCardDetails), {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Первый запуск", widthDp = 1100, heightDp = 770)
private fun BoardScreen_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        BoardScreen(previewBoardState.copy(board = null, projects = persistentListOf()), {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Загрузка", widthDp = 1100, heightDp = 770)
private fun BoardScreen_LoadingPreview() {
    AssisterPreview(padding = 0.dp) {
        BoardScreen(BoardUiState.Loading, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Ошибка проектов", widthDp = 1100, heightDp = 770)
private fun BoardScreen_ErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        BoardScreen(BoardUiState.ProjectsError, {}, Modifier.fillMaxSize())
    }
}

@Composable
private fun BoardScreenStatePreview(state: BoardUiState) {
    AssisterPreview(padding = 0.dp) { BoardScreen(state, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Загрузка доски", widthDp = 1100, heightDp = 770)
private fun BoardScreen_BoardLoadingPreview() = BoardScreenStatePreview(previewBoardState.copy(board = null, boardLoading = true))

@Composable
@Preview(name = "Ошибка доски", widthDp = 1100, heightDp = 770)
private fun BoardScreen_BoardErrorPreview() = BoardScreenStatePreview(previewBoardState.copy(board = null, boardError = true))

@Composable
@Preview(name = "Ошибка обновления доски", widthDp = 1100, heightDp = 770)
private fun BoardScreen_RefreshErrorPreview() = BoardScreenStatePreview(previewBoardState.copy(boardError = true))

@Composable
@Preview(name = "Выполненные скрыты", widthDp = 1100, heightDp = 770)
private fun BoardScreen_HideCompletedPreview() = BoardScreenStatePreview(previewBoardState.copy(hideCompleted = true))

@Composable
@Preview(name = "Фильтр сохраняется", widthDp = 1100, heightDp = 770)
private fun BoardScreen_FilterBusyPreview() = BoardScreenStatePreview(previewBoardState.copy(filterBusy = true))

@Composable
@Preview(name = "Ошибка фильтра", widthDp = 1100, heightDp = 770)
private fun BoardScreen_FilterErrorPreview() = BoardScreenStatePreview(previewBoardState.copy(filterError = true))

@Composable
@Preview(name = "Отмена действия", widthDp = 1100, heightDp = 770)
private fun BoardScreen_UndoPreview() = BoardScreenStatePreview(previewBoardState.copy(undoNotice = UndoNoticeItem(1, "Перемещено «Подготовить релиз»", "Следующая неделя")))
