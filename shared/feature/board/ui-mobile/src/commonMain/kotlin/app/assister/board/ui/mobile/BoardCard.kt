package app.assister.board.ui.mobile

import app.assister.board.ui.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import app.assister.board.api.*
import app.assister.core.ui.components.AssisterCardMeta
import app.assister.core.ui.components.cardMetaParts
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.core.ui.theme.AssisterRadius
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.ui.preview.previewBoard
import app.assister.board.ui.preview.previewBoardCard
import app.assister.board.ui.preview.previewBoardColumn
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun BoardCard(card: CardItem, column: ColumnItem, columns: List<ColumnItem>, group: List<CardItem>, moving: Boolean, moveFailed: Boolean, dragging: Boolean,
    onIntent: (BoardIntent) -> Unit, onBounds: (Rect) -> Unit, onStart: (Offset) -> Unit, onUpdate: (Offset) -> Unit, onEnd: () -> Unit, onCancel: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentStart by rememberUpdatedState(onStart)
    val currentUpdate by rememberUpdatedState(onUpdate)
    val currentEnd by rememberUpdatedState(onEnd)
    val currentCancel by rememberUpdatedState(onCancel)
    val index = group.indexOfFirst { it.id == card.id }
    val colors = AssisterTheme.colors
    val haptic = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().onGloballyPositioned { onBounds(it.boundsInRoot()) }.alpha(if (dragging) 0.5f else 1f).heightIn(min = AssisterSizes.Android.projectRow), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Выполнено: ${card.title}" }.toggleable(card.isDone, enabled = !card.statusSaving, role = Role.Checkbox) { if (it) haptic.performHapticFeedback(HapticFeedbackType.Confirm); onIntent(BoardIntent.SetCardDone(card.id, it)) }, contentAlignment = Alignment.Center) {
            val colors = AssisterTheme.colors
            val corner = AssisterRadius.tag
            val stroke = AssisterSizes.Stroke.control
            Canvas(Modifier.size(AssisterSizes.Android.checkbox)) {
                val radius = CornerRadius(corner.toPx())
                if (card.isDone) {
                    drawRoundRect(colors.accent, cornerRadius = radius)
                    val check = Path().apply { moveTo(size.width * .24f, size.height * .52f); lineTo(size.width * .43f, size.height * .71f); lineTo(size.width * .77f, size.height * .31f) }
                    drawPath(check, colors.onAccent, style = Stroke(size.width * .14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else {
                    val width = stroke.toPx()
                    drawRoundRect(colors.controlBorder, Offset(width / 2, width / 2), Size(size.width - width, size.height - width), cornerRadius = radius, style = Stroke(width))
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f).onGloballyPositioned { coordinates = it }.clickable { onIntent(BoardIntent.OpenCard(card.id)) }
                .then(if (!moving) Modifier.pointerInput(card.id) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset -> coordinates?.let { currentStart(it.localToRoot(offset)) } },
                        onDrag = { change, _ -> change.consume(); coordinates?.let { currentUpdate(it.localToRoot(change.position)) } },
                        onDragEnd = { currentEnd() },
                        onDragCancel = { currentCancel() },
                    )
                } else Modifier).padding(vertical = AssisterSpacing.s, horizontal = AssisterSpacing.xs),
            content = {
            Text(card.title, style = AssisterTheme.typography.body, color = if (card.isDone) colors.textDone else colors.textPrimary, textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None)
            AssisterCardMeta(cardMetaParts(card.deadline?.let(::displayDeadline), card.isOverdue, card.isDone, card.checklistDone, card.checklistTotal, card.commentCount, card.carryCount), card.isDone)
            if (card.statusError) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
            if (moveFailed && !moving) Text("Не удалось переместить карточку. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
        },
        )
        Box {
            Box(
                modifier = Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Переместить карточку ${card.title}" }
                    .clickable(enabled = !moving && (group.size > 1 || columns.any { it.id != column.id }), role = Role.Button) { menuOpen = true },
                contentAlignment = Alignment.Center,
                content = {
                Text("⋮", style = AssisterTheme.typography.body, color = colors.textSecondary)
            },
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = colors.surfaceRaised) {
                if (index > 0) DropdownMenuItem(text = { Text("Вверх") }, onClick = {
                    menuOpen = false; onIntent(BoardIntent.MoveCard(card.id, column.id, group[index - 1].id))
                })
                if (index >= 0 && index < group.lastIndex) DropdownMenuItem(text = { Text("Вниз") }, onClick = {
                    menuOpen = false; onIntent(BoardIntent.MoveCard(card.id, column.id, nextCardAfter(column.allCards, card.id, group[index + 1].id)))
                })
                BoardCardMoveMenu(columns, column.id) { target -> menuOpen = false; onIntent(BoardIntent.MoveCard(card.id, target, null)) }
            }
        }
    }
}

@Composable
private fun BoardCardPreview(card: CardItem = previewBoardCard, moving: Boolean = false, moveFailed: Boolean = false, dragging: Boolean = false) {
    AssisterMobilePreview(padding = AssisterSpacing.m) {
        BoardCard(
            card = card,
            column = previewBoardColumn,
            columns = previewBoard.columns,
            group = previewBoardColumn.allCards.filter { it.isDone == card.isDone },
            moving = moving,
            moveFailed = moveFailed,
            dragging = dragging,
            onIntent = {},
            onBounds = {},
            onStart = {},
            onUpdate = {},
            onEnd = {},
            onCancel = {},
        )
    }
}

@Composable
@Preview(name = "Открытая", widthDp = 412)
private fun BoardCard_OpenPreview() = BoardCardPreview()

@Composable
@Preview(name = "Просроченная", widthDp = 412)
private fun BoardCard_OverduePreview() = BoardCardPreview(previewBoardCard.copy(isOverdue = true, carryCount = 2))

@Composable
@Preview(name = "Выполненная", widthDp = 412)
private fun BoardCard_DonePreview() = BoardCardPreview(previewBoardCard.copy(isDone = true))

@Composable
@Preview(name = "Сохранение статуса", widthDp = 412)
private fun BoardCard_StatusSavingPreview() = BoardCardPreview(previewBoardCard.copy(statusSaving = true))

@Composable
@Preview(name = "Ошибка статуса", widthDp = 412)
private fun BoardCard_StatusErrorPreview() = BoardCardPreview(previewBoardCard.copy(statusError = true))

@Composable
@Preview(name = "Перенос", widthDp = 412)
private fun BoardCard_MovingPreview() = BoardCardPreview(moving = true)

@Composable
@Preview(name = "Ошибка переноса", widthDp = 412)
private fun BoardCard_MoveFailedPreview() = BoardCardPreview(moveFailed = true)

@Composable
@Preview(name = "Перетаскивание", widthDp = 412)
private fun BoardCard_DraggingPreview() = BoardCardPreview(dragging = true)
