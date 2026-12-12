package app.assister.board.ui.mobile

import app.assister.board.ui.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import app.assister.board.api.*
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.height
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.board.ui.preview.previewBoard
import app.assister.board.ui.preview.previewBoardColumn
import app.assister.board.ui.preview.previewCustomColumn
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun BoardColumn(column: ColumnItem, columns: List<ColumnItem>, hideCompleted: Boolean, movingIds: Set<String>, failedIds: Set<String>, onIntent: (BoardIntent) -> Unit, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(column.id, hideCompleted) { mutableStateOf(!hideCompleted) }
    val done = column.allCards.filter { it.isDone }
    val open = column.allCards.filterNot { it.isDone }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val edge = with(density) { AssisterSizes.Android.touchTarget.toPx() }
    val scrollStep = with(density) { AssisterSpacing.m.toPx() }
    val bounds = remember(column.id) { mutableStateMapOf<String, Rect>() }
    var listBounds by remember(column.id) { mutableStateOf<Rect?>(null) }
    var draggedId by remember(column.id) { mutableStateOf<String?>(null) }
    var point by remember(column.id) { mutableStateOf(Offset.Zero) }
    val currentCards by rememberUpdatedState(column.allCards)
    LaunchedEffect(draggedId, point, listBounds) {
        while (draggedId != null) {
            val area = listBounds ?: break
            val distance = when {
                point.y < area.top + edge -> -scrollStep
                point.y > area.bottom - edge -> scrollStep
                else -> 0f
            }
            if (distance != 0f && point.x in area.left..area.right) listState.scrollBy(distance)
            delay(16)
        }
    }
    fun finishDrag() {
        val id = draggedId
        val area = listBounds
        val source = currentCards.firstOrNull { it.id == id }
        if (id != null && area != null && area.contains(point) && source != null) {
            val group = currentCards.filter { it.isDone == source.isDone && it.id != id }
            val visible = group.mapNotNull { card -> bounds[card.id]?.let { card to it } }.sortedBy { it.second.top }
            val before = visible.firstOrNull { point.y < it.second.center.y }?.first?.id
                ?: visible.lastOrNull()?.first?.id?.let { nextCardAfter(currentCards, id, it) }
            if (visible.isNotEmpty() && before != nextCardAfter(currentCards, "", id)) onIntent(BoardIntent.MoveCard(id, column.id, before))
        }
        draggedId = null
    }
    LazyColumn(modifier.fillMaxWidth().onGloballyPositioned { listBounds = it.boundsInRoot() }, state = listState) {
        fun androidx.compose.foundation.lazy.LazyListScope.cardItems(cards: List<CardItem>) {
            items(cards, key = { it.id }) { card ->
                DisposableEffect(card.id) { onDispose { bounds.remove(card.id) } }
                val group = if (card.isDone) done else open
                Box(Modifier.animateItem()) { BoardCard(
                    card = card,
                    column = column,
                    columns = columns,
                    group = group,
                    moving = movingIds.contains(card.id),
                    moveFailed = failedIds.contains(card.id),
                    dragging = draggedId == card.id,
                    onIntent = onIntent,
                    onBounds = { bounds[card.id] = it },
                    onStart = { draggedId = card.id; point = it },
                    onUpdate = { point = it },
                    onEnd = { finishDrag() },
                    onCancel = { draggedId = null },
                ) }
            }
        }
        cardItems(open)
        if (open.isEmpty() && done.isEmpty()) item { AssisterStateMessage("Нет карточек", Modifier.fillMaxWidth().padding(AssisterSpacing.xl)) }
        if (done.isNotEmpty()) {
            item(key = "done-header") {
                Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).semantics { stateDescription = if (expanded) "Развернуто" else "Свернуто" }.clickable(role = Role.Button) { expanded = !expanded }.padding(horizontal = AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
                    Text("Выполнено · ${done.size}", Modifier.weight(1f), style = AssisterTheme.typography.body, color = AssisterTheme.colors.textSecondary)
                    Text(if (expanded) "скрыть" else "показать", style = AssisterTheme.typography.meta, color = AssisterTheme.colors.textSecondary)
                }
            }
            if (expanded) cardItems(done)
        }
    }
}

@Composable
private fun BoardColumnPreview(column: ColumnItem, hideCompleted: Boolean = false, movingIds: Set<String> = emptySet(), failedIds: Set<String> = emptySet()) {
    AssisterMobilePreview { BoardColumn(column, previewBoard.columns, hideCompleted, movingIds, failedIds, {}, Modifier.height(600.dp)) }
}

@Composable
@Preview(name = "Открытые и выполненные", widthDp = 412)
private fun BoardColumn_ContentPreview() = BoardColumnPreview(previewBoardColumn)

@Composable
@Preview(name = "Выполненные скрыты", widthDp = 412)
private fun BoardColumn_HiddenDonePreview() = BoardColumnPreview(previewBoardColumn, hideCompleted = true)

@Composable
@Preview(name = "Пустая", widthDp = 412)
private fun BoardColumn_EmptyPreview() = BoardColumnPreview(previewCustomColumn)

@Composable
@Preview(name = "Перенос и ошибка переноса", widthDp = 412)
private fun BoardColumn_MovingPreview() = BoardColumnPreview(previewBoardColumn, movingIds = setOf("release"), failedIds = setOf("tests"))
