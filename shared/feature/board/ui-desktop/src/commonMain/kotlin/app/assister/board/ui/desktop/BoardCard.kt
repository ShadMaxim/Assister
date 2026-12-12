package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardIntent
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.board.ui.preview.previewBoard
import app.assister.board.ui.preview.previewBoardCard
import app.assister.board.ui.preview.previewBoardColumn
import app.assister.core.ui.components.AssisterCardMeta
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.cardMetaParts
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object BoardCardDimens {
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingS = AssisterSpacing.s
    val progressStroke = AssisterSizes.Stroke.progress
    val navItem = AssisterSizes.Desktop.navItem
}

@Composable
internal fun BoardCard(card: CardItem, columns: List<ColumnItem>, currentColumnId: String, onIntent: (BoardIntent) -> Unit, selected: Boolean, dragging: Boolean, moving: Boolean, moveFailed: Boolean,
    onBounds: (Rect) -> Unit, onDispose: () -> Unit, onDragStart: (Offset) -> Unit, onDragUpdate: (Offset) -> Unit,
    onDragEnd: () -> Unit, onDragCancel: () -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.card
    val currentStart by rememberUpdatedState(onDragStart)
    val currentUpdate by rememberUpdatedState(onDragUpdate)
    val currentEnd by rememberUpdatedState(onDragEnd)
    val currentCancel by rememberUpdatedState(onDragCancel)
    var titleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var moveMenuOpen by remember { mutableStateOf(false) }
    DisposableEffect(card.id) { onDispose { onDispose() } }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates -> onBounds(Rect(coordinates.positionInRoot(), Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))) }
            .alpha(if (dragging) 0.5f else 1f)
            .background(if (selected) colors.surfaceSelected else colors.surfaceRaised, shape)
            .border(BoardCardDimens.hairlineStroke, if (selected) colors.accent else colors.borderDefault, shape)
            .semantics { this.selected = selected }
            .padding(BoardCardDimens.spacingS),
        horizontalArrangement = Arrangement.spacedBy(BoardCardDimens.spacingS),
        verticalAlignment = Alignment.Top,
        content = {
            AssisterCheckbox(
                checked = card.isDone,
                enabled = !card.statusSaving,
                onCheckedChange = { onIntent(BoardIntent.SetCardDone(card.id, it)) },
                modifier = Modifier.padding(top = BoardCardDimens.progressStroke),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = card.title,
                    modifier = Modifier.fillMaxWidth().onGloballyPositioned { titleCoordinates = it }
                        .clickable(role = Role.Button) { onIntent(BoardIntent.OpenCard(card.id)) }
                        .then(if (!moving) Modifier.pointerInput(card.id) {
                            detectDragGestures(
                                onDragStart = { offset -> titleCoordinates?.let { currentStart(it.localToRoot(offset)) } },
                                onDrag = { change, _ -> change.consume(); titleCoordinates?.let { currentUpdate(it.localToRoot(change.position)) } },
                                onDragEnd = { currentEnd() },
                                onDragCancel = { currentCancel() },
                            )
                        } else Modifier),
                    style = AssisterTheme.typography.listTitle,
                    maxLines = 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    color = if (card.isDone) colors.textDone else colors.textPrimary,
                    textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None,
                )
                AssisterCardMeta(
                    parts = cardMetaParts(
                        deadline = card.deadline?.let(::displayDeadline),
                        isOverdue = card.isOverdue,
                        isDone = card.isDone,
                        checklistDone = card.checklistDone,
                        checklistTotal = card.checklistTotal,
                        commentCount = card.commentCount,
                        carryCount = card.carryCount,
                    ),
                    isDone = card.isDone,
                )
                if (card.statusError) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
                if (moveFailed && !moving) Text(
                    text = "Не удалось переместить карточку. Попробуйте ещё раз.",
                    style = AssisterTheme.typography.caption,
                    color = colors.danger,
                )
            }
            Box {
                Box(
                    modifier = Modifier.width(BoardCardDimens.navItem).height(BoardCardDimens.navItem)
                        .semantics { contentDescription = "Переместить карточку ${card.title}" }
                        .clickable(enabled = !moving && columns.any { it.id != currentColumnId }, role = Role.Button) { moveMenuOpen = true },
                    contentAlignment = Alignment.Center,
                    content = {
                    Text("⋮", style = AssisterTheme.typography.body, color = colors.textMuted)
                },
                )
                DropdownMenu(expanded = moveMenuOpen, onDismissRequest = { moveMenuOpen = false }, containerColor = colors.surfaceRaised) {
                    BoardCardMoveMenu(columns, currentColumnId) { targetId ->
                        moveMenuOpen = false
                        onIntent(BoardIntent.MoveCard(card.id, targetId, null))
                    }
                }
            }
        },
    )
}

@Composable
@Preview(name = "Открытая", widthDp = 260)
private fun BoardCard_OpenPreview() {
    AssisterPreview {
        BoardCard(
            card = previewBoardCard,
            columns = previewBoard.columns,
            currentColumnId = previewBoardColumn.id,
            onIntent = {},
            selected = false,
            dragging = false,
            moving = false,
            moveFailed = false,
            onBounds = {},
            onDispose = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Выбранная и просроченная", widthDp = 260)
private fun BoardCard_SelectedPreview() {
    AssisterPreview {
        BoardCard(
            card = previewBoardCard.copy(isOverdue = true),
            columns = previewBoard.columns,
            currentColumnId = previewBoardColumn.id,
            onIntent = {},
            selected = true,
            dragging = false,
            moving = false,
            moveFailed = false,
            onBounds = {},
            onDispose = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Выполненная", widthDp = 260)
private fun BoardCard_DonePreview() {
    AssisterPreview {
        BoardCard(
            card = previewBoardCard.copy(isDone = true),
            columns = previewBoard.columns,
            currentColumnId = previewBoardColumn.id,
            onIntent = {},
            selected = false,
            dragging = false,
            moving = false,
            moveFailed = false,
            onBounds = {},
            onDispose = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Перенос", widthDp = 260)
private fun BoardCard_MovingPreview() {
    AssisterPreview {
        BoardCard(
            card = previewBoardCard,
            columns = previewBoard.columns,
            currentColumnId = previewBoardColumn.id,
            onIntent = {},
            selected = false,
            dragging = false,
            moving = true,
            moveFailed = false,
            onBounds = {},
            onDispose = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Ошибка переноса", widthDp = 260)
private fun BoardCard_MoveFailedPreview() {
    AssisterPreview {
        BoardCard(
            card = previewBoardCard,
            columns = previewBoard.columns,
            currentColumnId = previewBoardColumn.id,
            onIntent = {},
            selected = false,
            dragging = false,
            moving = false,
            moveFailed = true,
            onBounds = {},
            onDispose = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Сохранение статуса", widthDp = 260)
private fun BoardCard_StatusSavingPreview() {
    AssisterPreview {
        BoardCard(
            card = previewBoardCard.copy(statusSaving = true),
            columns = previewBoard.columns,
            currentColumnId = previewBoardColumn.id,
            onIntent = {},
            selected = false,
            dragging = false,
            moving = false,
            moveFailed = false,
            onBounds = {},
            onDispose = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Ошибка статуса", widthDp = 260)
private fun BoardCard_StatusErrorPreview() {
    AssisterPreview {
        BoardCard(
            card = previewBoardCard.copy(statusError = true),
            columns = previewBoard.columns,
            currentColumnId = previewBoardColumn.id,
            onIntent = {},
            selected = false,
            dragging = false,
            moving = false,
            moveFailed = false,
            onBounds = {},
            onDispose = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Перетаскивание, переносилась", widthDp = 260)
private fun BoardCard_DraggingPreview() {
    AssisterPreview {
        BoardCard(
            card = previewBoardCard.copy(carryCount = 2),
            columns = previewBoard.columns,
            currentColumnId = previewBoardColumn.id,
            onIntent = {},
            selected = false,
            dragging = true,
            moving = false,
            moveFailed = false,
            onBounds = {},
            onDispose = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}
