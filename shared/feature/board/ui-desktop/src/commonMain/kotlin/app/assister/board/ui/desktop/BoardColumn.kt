package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardIntent
import app.assister.board.api.ColumnItem
import app.assister.board.ui.preview.previewBoard
import app.assister.board.ui.preview.previewBoardColumn
import app.assister.board.ui.preview.previewBoardCard
import app.assister.board.ui.preview.previewCustomColumn
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object BoardColumnDimens {
    val column = AssisterSizes.Desktop.column
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingXs = AssisterSpacing.xs
    val spacingColumnInset = AssisterSpacing.columnInset
    val progressStroke = AssisterSizes.Stroke.progress
}

@Composable
internal fun BoardColumn(column: ColumnItem, columns: List<ColumnItem>, onIntent: (BoardIntent) -> Unit, renaming: Boolean, renameFailed: Boolean,
    deleting: Boolean, deleteFailed: Boolean, moving: Boolean, moveFailed: Boolean, canMoveLeft: Boolean, canMoveRight: Boolean,
    isDragTarget: Boolean, onMove: (Int) -> Unit, onDragStart: (Offset) -> Unit, onDragUpdate: (Offset) -> Unit,
    onDragEnd: () -> Unit, onDragCancel: () -> Unit,
    cardDrag: CardDrag?, movingCards: Set<String>, cardMoveFailures: Set<String>, selectedCardId: String?,
    addRequest: Int, boardFocus: FocusRequester,
    onColumnBounds: (Rect) -> Unit, onColumnDispose: () -> Unit, onScrollState: (ScrollState) -> Unit,
    onCardBounds: (String, Rect) -> Unit, onCardDispose: (String) -> Unit,
    onCardDragStart: (String, Offset) -> Unit, onCardDragUpdate: (String, Offset) -> Unit,
    onCardDragEnd: (String) -> Unit, onCardDragCancel: () -> Unit,
    doneExpanded: Boolean = true, onToggleDone: () -> Unit = {}) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val verticalScroll = rememberScrollState()
    SideEffect { onScrollState(verticalScroll) }
    DisposableEffect(column.id) { onDispose { onColumnDispose() } }
    Column(
        modifier = Modifier.width(BoardColumnDimens.column).fillMaxHeight().onGloballyPositioned { onColumnBounds(it.boundsInRoot()) }
            .then(if (isDragTarget) Modifier.border(BoardColumnDimens.hairlineStroke, colors.accent, AssisterTheme.shapes.item) else Modifier)
            .verticalScroll(verticalScroll),
        verticalArrangement = Arrangement.spacedBy(BoardColumnDimens.spacingXs),
        content = {
            ColumnHeader(column, onIntent, renaming, renameFailed, deleting, deleteFailed, moving, moveFailed, canMoveLeft, canMoveRight, onMove, onDragStart, onDragUpdate, onDragEnd, onDragCancel)
            column.progress?.let { progress ->
                Box(Modifier.fillMaxWidth().padding(horizontal = BoardColumnDimens.spacingColumnInset).padding(bottom = BoardColumnDimens.spacingXs)) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(BoardColumnDimens.progressStroke).background(colors.track)
                            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
                        content = {
                        Box(Modifier.fillMaxWidth(progress).height(BoardColumnDimens.progressStroke).background(colors.accent))
                    },
                    )
                }
            }
            @Composable fun renderCard(card: app.assister.board.api.CardItem) {
                key(card.id) {
                    if (cardDrag?.targetColumnId == column.id && cardDrag.beforeCardId == card.id) CardInsertionMarker()
                    BoardCard(
                        card = card,
                        columns = columns,
                        currentColumnId = column.id,
                        onIntent = onIntent,
                        selected = card.id == selectedCardId,
                        dragging = cardDrag?.id == card.id,
                        moving = card.id in movingCards,
                        moveFailed = card.id in cardMoveFailures,
                        onBounds = { onCardBounds(card.id, it) },
                        onDispose = { onCardDispose(card.id) },
                        onDragStart = { onCardDragStart(card.id, it) },
                        onDragUpdate = { onCardDragUpdate(card.id, it) },
                        onDragEnd = { onCardDragEnd(card.id) },
                        onDragCancel = onCardDragCancel,
                    )
                }
            }
            column.cards.filterNot { it.isDone }.forEach { renderCard(it) }
            val doneCount = column.allCards.count { it.isDone }
            if (doneCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (doneExpanded) "Развернуто" else "Свернуто" }
                        .clickable(role = Role.Button, onClick = onToggleDone).padding(BoardColumnDimens.spacingColumnInset),
                    content = {
                    Text("Выполнено · $doneCount", Modifier.weight(1f), style = typography.caption, color = colors.textSecondary)
                    Text(if (doneExpanded) "скрыть" else "показать", style = typography.meta, color = colors.textSecondary)
                },
                )
                if (doneExpanded) column.cards.filter { it.isDone }.forEach { renderCard(it) }
            }
            if (cardDrag?.targetColumnId == column.id && cardDrag.beforeCardId == null) CardInsertionMarker()
            AddCardControl(column.title, addRequest, onDismiss = { boardFocus.requestFocus() }) { onIntent(BoardIntent.AddCard(column.id, it)) }
        },
    )
}

@Composable
@Preview(name = "Текущая неделя", widthDp = 300, heightDp = 450)
private fun BoardColumn_CurrentPreview() {
    AssisterPreview {
        val focus = remember { FocusRequester() }
        BoardColumn(
            column = previewBoardColumn,
            columns = previewBoard.columns,
            onIntent = {},
            renaming = false,
            renameFailed = false,
            deleting = false,
            deleteFailed = false,
            moving = false,
            moveFailed = false,
            canMoveLeft = false,
            canMoveRight = false,
            isDragTarget = false,
            onMove = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
            cardDrag = null,
            movingCards = emptySet(),
            cardMoveFailures = emptySet(),
            selectedCardId = null,
            addRequest = 0,
            boardFocus = focus,
            onColumnBounds = {},
            onColumnDispose = {},
            onScrollState = {},
            onCardBounds = { _, _ -> },
            onCardDispose = {},
            onCardDragStart = { _, _ -> },
            onCardDragUpdate = { _, _ -> },
            onCardDragEnd = {},
            onCardDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Пустая колонка", widthDp = 300, heightDp = 450)
private fun BoardColumn_EmptyCustomPreview() {
    AssisterPreview {
        val focus = remember { FocusRequester() }
        BoardColumn(
            column = previewCustomColumn,
            columns = previewBoard.columns,
            onIntent = {},
            renaming = false,
            renameFailed = false,
            deleting = false,
            deleteFailed = false,
            moving = false,
            moveFailed = false,
            canMoveLeft = false,
            canMoveRight = false,
            isDragTarget = false,
            onMove = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
            cardDrag = null,
            movingCards = emptySet(),
            cardMoveFailures = emptySet(),
            selectedCardId = null,
            addRequest = 0,
            boardFocus = focus,
            onColumnBounds = {},
            onColumnDispose = {},
            onScrollState = {},
            onCardBounds = { _, _ -> },
            onCardDispose = {},
            onCardDragStart = { _, _ -> },
            onCardDragUpdate = { _, _ -> },
            onCardDragEnd = {},
            onCardDragCancel = {},
        )
    }
}

@Composable
private fun BoardColumnStatePreview(
    column: ColumnItem = previewBoardColumn, renaming: Boolean = false, renameFailed: Boolean = false, deleting: Boolean = false,
    deleteFailed: Boolean = false, moving: Boolean = false, moveFailed: Boolean = false, isDragTarget: Boolean = false,
    movingCards: Set<String> = emptySet(), cardMoveFailures: Set<String> = emptySet(), selectedCardId: String? = null, addRequest: Int = 0,
) {
    AssisterPreview {
        val focus = remember { FocusRequester() }
        BoardColumn(
            column = column,
            columns = previewBoard.columns,
            onIntent = {},
            renaming = renaming,
            renameFailed = renameFailed,
            deleting = deleting,
            deleteFailed = deleteFailed,
            moving = moving,
            moveFailed = moveFailed,
            canMoveLeft = true,
            canMoveRight = true,
            isDragTarget = isDragTarget,
            onMove = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
            cardDrag = null,
            movingCards = movingCards,
            cardMoveFailures = cardMoveFailures,
            selectedCardId = selectedCardId,
            addRequest = addRequest,
            boardFocus = focus,
            onColumnBounds = {},
            onColumnDispose = {},
            onScrollState = {},
            onCardBounds = { _, _ -> },
            onCardDispose = {},
            onCardDragStart = { _, _ -> },
            onCardDragUpdate = { _, _ -> },
            onCardDragEnd = {},
            onCardDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Выбранная карточка", widthDp = 300, heightDp = 450)
private fun BoardColumn_SelectedCardPreview() = BoardColumnStatePreview(selectedCardId = previewBoardCard.id)

@Composable
@Preview(name = "Добавление карточки", widthDp = 300, heightDp = 450)
private fun BoardColumn_AddCardPreview() = BoardColumnStatePreview(addRequest = 1)

@Composable
@Preview(name = "Цель перетаскивания", widthDp = 300, heightDp = 450)
private fun BoardColumn_DragTargetPreview() = BoardColumnStatePreview(isDragTarget = true)

@Composable
@Preview(name = "Перенос карточек", widthDp = 300, heightDp = 450)
private fun BoardColumn_MovingCardsPreview() = BoardColumnStatePreview(movingCards = setOf(previewBoardCard.id), cardMoveFailures = setOf("tests"))

@Composable
@Preview(name = "Переименование", widthDp = 300, heightDp = 450)
private fun BoardColumn_RenamingPreview() = BoardColumnStatePreview(previewCustomColumn, renaming = true)

@Composable
@Preview(name = "Ошибка переименования", widthDp = 300, heightDp = 450)
private fun BoardColumn_RenameFailedPreview() = BoardColumnStatePreview(previewCustomColumn, renameFailed = true)

@Composable
@Preview(name = "Удаление", widthDp = 300, heightDp = 450)
private fun BoardColumn_DeletingPreview() = BoardColumnStatePreview(previewCustomColumn, deleting = true)

@Composable
@Preview(name = "Ошибка удаления", widthDp = 300, heightDp = 450)
private fun BoardColumn_DeleteFailedPreview() = BoardColumnStatePreview(previewCustomColumn, deleteFailed = true)

@Composable
@Preview(name = "Перемещение колонки", widthDp = 300, heightDp = 450)
private fun BoardColumn_MovingPreview() = BoardColumnStatePreview(previewCustomColumn, moving = true)

@Composable
@Preview(name = "Ошибка перемещения колонки", widthDp = 300, heightDp = 450)
private fun BoardColumn_MoveFailedPreview() = BoardColumnStatePreview(previewCustomColumn, moveFailed = true)
