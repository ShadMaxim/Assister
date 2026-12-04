package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardIntent
import app.assister.board.api.ColumnItem
import app.assister.board.ui.preview.previewBoard
import app.assister.board.ui.preview.previewBoardColumn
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
    onCardDragEnd: (String) -> Unit, onCardDragCancel: () -> Unit) {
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
    ) {
        ColumnHeader(column, onIntent, renaming, renameFailed, deleting, deleteFailed, moving, moveFailed, canMoveLeft, canMoveRight, onMove, onDragStart, onDragUpdate, onDragEnd, onDragCancel)
        column.progress?.let { progress ->
            Box(Modifier.fillMaxWidth().padding(horizontal = BoardColumnDimens.spacingColumnInset).padding(bottom = BoardColumnDimens.spacingXs)) {
                Box(Modifier.fillMaxWidth().height(BoardColumnDimens.progressStroke).background(colors.track)
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }) {
                    Box(Modifier.fillMaxWidth(progress).height(BoardColumnDimens.progressStroke).background(colors.accent))
                }
            }
        }
        column.cards.forEach { card ->
            key(card.id) {
                if (cardDrag?.targetColumnId == column.id && cardDrag.beforeCardId == card.id) CardInsertionMarker()
                BoardCard(card = card, columns = columns, currentColumnId = column.id, onIntent = onIntent, selected = card.id == selectedCardId, dragging = cardDrag?.id == card.id,
                    moving = card.id in movingCards, moveFailed = card.id in cardMoveFailures,
                    onBounds = { onCardBounds(card.id, it) }, onDispose = { onCardDispose(card.id) },
                    onDragStart = { onCardDragStart(card.id, it) }, onDragUpdate = { onCardDragUpdate(card.id, it) },
                    onDragEnd = { onCardDragEnd(card.id) }, onDragCancel = onCardDragCancel)
            }
        }
        if (cardDrag?.targetColumnId == column.id && cardDrag.beforeCardId == null) CardInsertionMarker()
        AddCardControl(column.title, addRequest, onDismiss = { boardFocus.requestFocus() }) { onIntent(BoardIntent.AddCard(column.id, it)) }
    }
}

@Composable
@Preview(name = "Текущая неделя", widthDp = 300, heightDp = 450)
private fun BoardColumn_CurrentPreview() {
    AssisterPreview {
        val focus = remember { FocusRequester() }
        BoardColumn(
            column = previewBoardColumn, columns = previewBoard.columns, onIntent = {}, renaming = false, renameFailed = false,
            deleting = false, deleteFailed = false, moving = false, moveFailed = false, canMoveLeft = false,
            canMoveRight = false, isDragTarget = false, onMove = {}, onDragStart = {}, onDragUpdate = {}, onDragEnd = {},
            onDragCancel = {}, cardDrag = null, movingCards = emptySet(), cardMoveFailures = emptySet(),
            selectedCardId = null, addRequest = 0, boardFocus = focus, onColumnBounds = {}, onColumnDispose = {},
            onScrollState = {}, onCardBounds = { _, _ -> }, onCardDispose = {}, onCardDragStart = { _, _ -> },
            onCardDragUpdate = { _, _ -> }, onCardDragEnd = {}, onCardDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Пустая колонка", widthDp = 300, heightDp = 450)
private fun BoardColumn_EmptyCustomPreview() {
    AssisterPreview {
        val focus = remember { FocusRequester() }
        BoardColumn(
            column = previewCustomColumn, columns = previewBoard.columns, onIntent = {}, renaming = false, renameFailed = false,
            deleting = false, deleteFailed = false, moving = false, moveFailed = false, canMoveLeft = false,
            canMoveRight = false, isDragTarget = false, onMove = {}, onDragStart = {}, onDragUpdate = {}, onDragEnd = {},
            onDragCancel = {}, cardDrag = null, movingCards = emptySet(), cardMoveFailures = emptySet(),
            selectedCardId = null, addRequest = 0, boardFocus = focus, onColumnBounds = {}, onColumnDispose = {},
            onScrollState = {}, onCardBounds = { _, _ -> }, onCardDispose = {}, onCardDragStart = { _, _ -> },
            onCardDragUpdate = { _, _ -> }, onCardDragEnd = {}, onCardDragCancel = {},
        )
    }
}
