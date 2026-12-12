package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardItem
import app.assister.board.api.ColumnItem
import app.assister.board.api.UndoNoticeItem
import app.assister.board.ui.preview.previewBoard
import app.assister.board.ui.preview.previewBoardState
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private object BoardAreaDimens {
    val column = AssisterSizes.Desktop.column
    val spacingM = AssisterSpacing.m
    val spacingXxl = AssisterSpacing.xxl
    val spacingS = AssisterSpacing.s
    val spacingXl = AssisterSpacing.xl
    val spacingL = AssisterSpacing.l
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingXs = AssisterSpacing.xs
}

@Composable
internal fun BoardArea(
    board: BoardItem,
    weekLabel: String,
    timeUntilClose: String,
    onIntent: (BoardIntent) -> Unit,
    renaming: Set<String>,
    renameFailures: Set<String>,
    deleting: Set<String>,
    deleteFailures: Set<String>,
    moving: Set<String>,
    moveFailures: Set<String>,
    movingCards: Set<String>,
    cardMoveFailures: Set<String>,
    hideCompleted: Boolean,
    filterBusy: Boolean,
    filterError: Boolean,
    selectedCardId: String?,
    boardFocus: FocusRequester,
    undoNotice: UndoNoticeItem?,
    onEditDeadline: (String) -> Unit,
    onComment: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val scroll = rememberScrollState()
    val dragFocus = boardFocus
    val density = LocalDensity.current
    val step = with(density) { (BoardAreaDimens.column + BoardAreaDimens.spacingM).toPx() }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    var drag by remember { mutableStateOf<ColumnDrag?>(null) }
    var cardDrag by remember { mutableStateOf<CardDrag?>(null) }
    val columnBounds = remember { mutableStateMapOf<String, Rect>() }
    val cardBounds = remember { mutableStateMapOf<String, Rect>() }
    val columnScrolls = remember { mutableStateMapOf<String, ScrollState>() }
    var keyboardCardId by rememberSaveable(board.projectId) { mutableStateOf<String?>(null) }
    var previousIndex by rememberSaveable(board.projectId) { mutableStateOf(0) }
    var boardFocused by remember { mutableStateOf(false) }
    var addRequest by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val doneExpansion = remember(board.projectId, hideCompleted) { mutableStateMapOf<String, Boolean>() }
    val displayColumns = board.columns.map { column ->
        val open = column.allCards.filterNot { it.isDone }
        val done = column.allCards.filter { it.isDone }
        val expanded = doneExpansion[column.id] ?: !hideCompleted
        column.copy(cards = (open + if (expanded) done else emptyList()).toImmutableList())
    }
    val cards = displayColumns.flatMap { column -> column.cards.map { column.id to it } }
    LaunchedEffect(selectedCardId) { if (selectedCardId != null) keyboardCardId = selectedCardId }
    LaunchedEffect(cards.map { it.second.id }, keyboardCardId) {
        val id = keyboardCardId ?: return@LaunchedEffect
        val index = cards.indexOfFirst { it.second.id == id }
        if (index >= 0) previousIndex = index
        else keyboardCardId = cards.getOrNull(previousIndex.coerceAtMost(cards.lastIndex))?.second?.id
    }
    LaunchedEffect(board.projectId) { if (selectedCardId == null) boardFocus.requestFocus() }
    LaunchedEffect(keyboardCardId, boardFocused) {
        if (!boardFocused) return@LaunchedEffect
        val id = keyboardCardId ?: return@LaunchedEffect
        val columnId = cards.firstOrNull { it.second.id == id }?.first ?: return@LaunchedEffect
        val bounds = cardBounds[id] ?: return@LaunchedEffect
        if (bounds.left < viewport.left) scroll.scrollBy(bounds.left - viewport.left)
        else if (bounds.right > viewport.right) scroll.scrollBy(bounds.right - viewport.right)
        val colBounds = columnBounds[columnId] ?: return@LaunchedEffect
        val visibleTop = maxOf(colBounds.top, viewport.top)
        val visibleBottom = minOf(colBounds.bottom, viewport.bottom)
        if (bounds.top < visibleTop) columnScrolls[columnId]?.scrollBy(bounds.top - visibleTop)
        else if (bounds.bottom > visibleBottom) columnScrolls[columnId]?.scrollBy(bounds.bottom - visibleBottom)
    }
    fun updateCardDrag(id: String, point: Offset) {
        if (!viewport.contains(point)) { cardDrag = CardDrag(id, point, null, null); return }
        val target = displayColumns.firstOrNull { columnBounds[it.id]?.contains(point) == true }
        if (target == null) { cardDrag = CardDrag(id, point, null, null); return }
        val before = target.cards.firstOrNull { card -> card.id != id && (cardBounds[card.id]?.center?.y ?: Float.POSITIVE_INFINITY) > point.y }
        cardDrag = CardDrag(id, point, target.id, before?.id)
    }
    fun updateDrag(id: String, point: Offset) {
        val source = board.columns.indexOfFirst { it.id == id }
        if (source < 0) { drag = null; return }
        val target = ((point.x - viewport.left + scroll.value) / step).toInt().coerceIn(0, board.columns.lastIndex)
        drag = ColumnDrag(id, target, viewport.contains(point), point)
    }
    val edge = with(density) { (BoardAreaDimens.spacingXxl * 2).toPx() }
    val scrollStep = with(density) { BoardAreaDimens.spacingS.toPx() }
    LaunchedEffect(drag?.id) {
        while (isActive && drag != null) {
            delay(16)
            val current = drag ?: break
            if (!current.valid) continue
            val delta = when {
                current.point.x < viewport.left + edge -> -scrollStep
                current.point.x > viewport.right - edge -> scrollStep
                else -> 0f
            }
            if (delta != 0f && scroll.scrollBy(delta) != 0f) updateDrag(current.id, current.point)
        }
    }
    LaunchedEffect(cardDrag?.id) {
        while (isActive && cardDrag != null) {
            delay(16)
            val current = cardDrag ?: break
            if (!viewport.contains(current.point)) continue
            val horizontal = when {
                current.point.x < viewport.left + edge -> -scrollStep
                current.point.x > viewport.right - edge -> scrollStep
                else -> 0f
            }
            if (horizontal != 0f) scroll.scrollBy(horizontal)
            val targetBounds = current.targetColumnId?.let { columnBounds[it] }
            if (targetBounds != null) {
                val vertical = when {
                    current.point.y < targetBounds.top + edge -> -scrollStep
                    current.point.y > targetBounds.bottom - edge -> scrollStep
                    else -> 0f
                }
                if (vertical != 0f) current.targetColumnId.let { columnScrolls[it]?.scrollBy(vertical) }
            }
            updateCardDrag(current.id, current.point)
        }
    }
    Column(
        modifier = modifier.fillMaxHeight().onPreviewKeyEvent { event ->
            if ((drag != null || cardDrag != null) && event.key == Key.Escape && event.type == KeyEventType.KeyDown) { drag = null; cardDrag = null; true } else false
        }.onKeyEvent { event ->
            if (boardFocused && drag == null && cardDrag == null && undoShortcut(event, undoNotice, onIntent)) true
            else if (!boardFocused || event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed || event.isShiftPressed || drag != null || cardDrag != null) false
            else {
                val index = cards.indexOfFirst { it.second.id == keyboardCardId }
                val selected = cards.getOrNull(index)
                when (event.key) {
                    Key.J, Key.K -> {
                        if (cards.isNotEmpty()) {
                            val next = if (index < 0) { if (event.key == Key.J) 0 else cards.lastIndex }
                                else (index + if (event.key == Key.J) 1 else -1).coerceIn(0, cards.lastIndex)
                            keyboardCardId = cards[next].second.id; previousIndex = next
                        }
                        true
                    }
                    Key.E, Key.Enter -> { selected?.let { onIntent(BoardIntent.OpenCard(it.second.id)) }; selected != null }
                    Key.X -> { selected?.takeUnless { it.second.statusSaving }?.let { onIntent(BoardIntent.SetCardDone(it.second.id, !it.second.isDone)) }; selected != null }
                    Key.N -> {
                        val columnId = selected?.first ?: board.columns.firstOrNull()?.id
                        if (columnId != null) addRequest = columnId to ((addRequest?.second ?: 0) + 1)
                        columnId != null
                    }
                    Key.D -> { selected?.let { onEditDeadline(it.second.id) }; selected != null }
                    Key.C -> { selected?.let { onComment(it.second.id) }; selected != null }
                    else -> false
                }
            }
        }.focusRequester(dragFocus).onFocusChanged { boardFocused = it.isFocused }.focusable().padding(BoardAreaDimens.spacingXl),
        verticalArrangement = Arrangement.spacedBy(BoardAreaDimens.spacingL),
        content = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(BoardAreaDimens.spacingM)) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(BoardAreaDimens.spacingM)) {
                    Text(board.projectName, style = typography.screenTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    val weekDetails = listOf(weekLabel, board.progressLabel, timeUntilClose).filter { it.isNotEmpty() }.joinToString(" · ")
                    Text(weekDetails, style = typography.meta, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    text = "Скрыть выполненные",
                    modifier = Modifier.background(if (hideCompleted) colors.surfaceSelected else colors.bgBase, AssisterTheme.shapes.item)
                        .border(BoardAreaDimens.hairlineStroke, colors.borderStrong, AssisterTheme.shapes.item)
                        .toggleable(value = hideCompleted, enabled = !filterBusy, role = Role.Checkbox) { onIntent(BoardIntent.SetHideCompleted(it)) }
                        .padding(horizontal = BoardAreaDimens.spacingM, vertical = BoardAreaDimens.spacingXs),
                    style = typography.caption,
                    color = if (filterBusy) colors.textMuted else colors.textPrimary,
                    maxLines = 1,
                )
            }
            if (filterError) AssisterStateMessage("Не удалось загрузить или сохранить настройку фильтра.", onRetry = { onIntent(BoardIntent.RetryFilter) })
            Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { viewport = it.boundsInRoot() }) {
                Row(Modifier.fillMaxHeight().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(BoardAreaDimens.spacingM)) {
                    displayColumns.forEachIndexed { index, column ->
                        key(column.id) {
                            BoardColumn(
                                column = column,
                                columns = displayColumns,
                                onIntent = onIntent,
                                renaming = column.id in renaming,
                                renameFailed = column.id in renameFailures,
                                deleting = column.id in deleting,
                                deleteFailed = column.id in deleteFailures,
                                moving = column.id in moving,
                                moveFailed = column.id in moveFailures,
                                canMoveLeft = index > 0,
                                canMoveRight = index < board.columns.lastIndex,
                                isDragTarget = drag?.valid == true && drag?.target == index && drag?.id != column.id,
                                onMove = { delta -> moveColumn(board.columns, column.id, index + delta)?.let(onIntent) },
                                onDragStart = { point -> dragFocus.requestFocus(); updateDrag(column.id, point) },
                                onDragUpdate = { point -> if (drag?.id == column.id) updateDrag(column.id, point) },
                                onDragEnd = {
                                    val current = drag
                                    if (current?.id == column.id && current.valid) moveColumn(board.columns, column.id, current.target)?.let(onIntent)
                                    drag = null
                                },
                                onDragCancel = { drag = null },
                                cardDrag = cardDrag,
                                movingCards = movingCards,
                                cardMoveFailures = cardMoveFailures,
                                selectedCardId = selectedCardId ?: keyboardCardId,
                                addRequest = addRequest?.takeIf { it.first == column.id }?.second ?: 0,
                                boardFocus = boardFocus,
                                onColumnBounds = { columnBounds[column.id] = it },
                                onColumnDispose = { columnBounds.remove(column.id); columnScrolls.remove(column.id) },
                                onScrollState = { columnScrolls[column.id] = it },
                                onCardBounds = { id, rect -> cardBounds[id] = rect },
                                onCardDispose = { cardBounds.remove(it) },
                                onCardDragStart = { id, point -> dragFocus.requestFocus(); updateCardDrag(id, point) },
                                onCardDragUpdate = { id, point -> if (cardDrag?.id == id) updateCardDrag(id, point) },
                                doneExpanded = doneExpansion[column.id] ?: !hideCompleted,
                                onToggleDone = { doneExpansion[column.id] = !(doneExpansion[column.id] ?: !hideCompleted) },
                                onCardDragEnd = { id ->
                                    val current = cardDrag
                                    if (current?.id == id && current.targetColumnId != null) {
                                        onIntent(BoardIntent.MoveCard(id, current.targetColumnId, current.beforeCardId))
                                    }
                                    cardDrag = null
                                },
                                onCardDragCancel = { cardDrag = null },
                            )
                        }
                    }
                    SubmitField(placeholder = "+ Колонка", onSubmit = { onIntent(BoardIntent.AddColumn(it)) }, modifier = Modifier.width(BoardAreaDimens.column))
                }
            }
        },
    )
}

private data class ColumnDrag(val id: String, val target: Int, val valid: Boolean, val point: Offset)

internal data class CardDrag(val id: String, val point: Offset, val targetColumnId: String?, val beforeCardId: String?)

internal fun moveColumn(columns: List<ColumnItem>, id: String, target: Int): BoardIntent.MoveColumn? {
    val from = columns.indexOfFirst { it.id == id && it.isCustom }
    if (from < 0 || target !in columns.indices || from == target) return null
    val rest = columns.filterNot { it.id == id }
    return BoardIntent.MoveColumn(id, rest.getOrNull(target)?.id)
}

@Composable
@Preview(name = "Колонки и карточки", widthDp = 850, heightDp = 580)
private fun BoardArea_ColumnsPreview() {
    AssisterPreview(padding = 0.dp) {
        val focus = remember { FocusRequester() }
        BoardArea(
            board = previewBoard,
            weekLabel = previewBoardState.weekLabel,
            timeUntilClose = previewBoardState.timeUntilClose,
            onIntent = {},
            renaming = emptySet(),
            renameFailures = emptySet(),
            deleting = emptySet(),
            deleteFailures = emptySet(),
            moving = emptySet(),
            moveFailures = emptySet(),
            movingCards = emptySet(),
            cardMoveFailures = emptySet(),
            hideCompleted = false,
            filterBusy = false,
            filterError = false,
            selectedCardId = null,
            boardFocus = focus,
            undoNotice = null,
            onEditDeadline = {},
            onComment = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}
