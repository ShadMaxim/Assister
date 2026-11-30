package app.assister.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.UndoNoticeItem
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun BoardContent(component: BoardComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    BoardScreen(state = state, onIntent = component::onIntent, modifier = modifier)
}

@Composable
internal fun BoardScreen(
    state: BoardUiState,
    onIntent: (BoardIntent) -> Unit,
    modifier: Modifier = Modifier,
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
    Box(modifier.background(colors.bgBase).onKeyEvent { event ->
        if (selectedCard != null && !selectedCard.titleSaving && !selectedCard.descriptionSaving && event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
            onIntent(BoardIntent.CloseCard); true
        } else false
    }) {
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
                    AssisterStateMessage(message, Modifier.align(Alignment.Center),
                        onRetry = if (state.boardError) ({ onIntent(BoardIntent.RetryBoard) }) else null)
                } else {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val panelWidth = minOf(AssisterSizes.Desktop.cardPanel, maxWidth * 0.6f)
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
                                CardDetailsPanel(selectedCard, { onIntent(BoardIntent.CloseCard) }, { onIntent(BoardIntent.SetCardDeadline(selectedCard.id, it)) },
                                    { onIntent(BoardIntent.SetCardTitle(selectedCard.id, it)) }, { onIntent(BoardIntent.SetCardDescription(selectedCard.id, it)) }, onIntent, undoNotice = undoNotice, autoEditDeadline = deadlineRequestCardId == selectedCard.id, autoComment = commentRequestCardId == selectedCard.id, modifier = Modifier.width(panelWidth)
                                    .onKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight &&
                                            event.isShiftPressed && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed &&
                                            selectedCard.id !in state.movingCardIds && nextColumn != null) {
                                            onIntent(BoardIntent.MoveCard(selectedCard.id, nextColumn.id, null)); true
                                        } else false
                                    })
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
                modifier = Modifier.align(Alignment.BottomCenter).padding(AssisterSpacing.xl),
                destination = undoNotice.destination,
                busy = undoNotice.busy,
                error = undoNotice.error,
            )
        }
    }
}

internal fun undoShortcut(event: KeyEvent, notice: UndoNoticeItem?, onIntent: (BoardIntent) -> Unit): Boolean {
    if (notice == null || event.type != KeyEventType.KeyDown || event.key != Key.Z || !event.isMetaPressed || event.isShiftPressed || event.isAltPressed || event.isCtrlPressed) return false
    if (!notice.busy) onIntent(BoardIntent.Undo(notice.id))
    return true
}

@Composable
private fun BoardArea(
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
    val step = with(density) { (AssisterSizes.Desktop.column + AssisterSpacing.m).toPx() }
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
    val cards = board.columns.flatMap { column -> column.cards.map { column.id to it } }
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
        val target = board.columns.firstOrNull { columnBounds[it.id]?.contains(point) == true }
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
    val edge = with(density) { (AssisterSpacing.xxl * 2).toPx() }
    val scrollStep = with(density) { AssisterSpacing.s.toPx() }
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
        }.focusRequester(dragFocus).onFocusChanged { boardFocused = it.isFocused }.focusable().padding(AssisterSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
                Text(board.projectName, style = typography.screenTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                val weekDetails = listOf(weekLabel, board.progressLabel, timeUntilClose).filter { it.isNotEmpty() }.joinToString(" · ")
                Text(weekDetails, style = typography.meta, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("Скрыть выполненные", Modifier.background(if (hideCompleted) colors.surfaceSelected else colors.bgBase, AssisterTheme.shapes.item)
                .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.item)
                .toggleable(value = hideCompleted, enabled = !filterBusy, role = Role.Checkbox) { onIntent(BoardIntent.SetHideCompleted(it)) }
                .padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.xs),
                style = typography.caption, color = if (filterBusy) colors.textMuted else colors.textPrimary, maxLines = 1)
        }
        if (filterError) AssisterStateMessage("Не удалось загрузить или сохранить настройку фильтра.", onRetry = { onIntent(BoardIntent.RetryFilter) })
        Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { viewport = it.boundsInRoot() }) {
            Row(Modifier.fillMaxHeight().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
                board.columns.forEachIndexed { index, column ->
                    key(column.id) {
                        BoardColumn(column = column, columns = board.columns, onIntent = onIntent, renaming = column.id in renaming,
                            renameFailed = column.id in renameFailures, deleting = column.id in deleting,
                            deleteFailed = column.id in deleteFailures, moving = column.id in moving, moveFailed = column.id in moveFailures,
                            canMoveLeft = index > 0, canMoveRight = index < board.columns.lastIndex,
                            isDragTarget = drag?.valid == true && drag?.target == index && drag?.id != column.id,
                            onMove = { delta -> moveColumn(board.columns, column.id, index + delta)?.let(onIntent) },
                            onDragStart = { point -> dragFocus.requestFocus(); updateDrag(column.id, point) },
                            onDragUpdate = { point -> if (drag?.id == column.id) updateDrag(column.id, point) },
                            onDragEnd = {
                                val current = drag
                                if (current?.id == column.id && current.valid) moveColumn(board.columns, column.id, current.target)?.let(onIntent)
                                drag = null
                            }, onDragCancel = { drag = null },
                            cardDrag = cardDrag, movingCards = movingCards, cardMoveFailures = cardMoveFailures, selectedCardId = selectedCardId ?: keyboardCardId,
                            addRequest = addRequest?.takeIf { it.first == column.id }?.second ?: 0, boardFocus = boardFocus,
                            onColumnBounds = { columnBounds[column.id] = it },
                            onColumnDispose = { columnBounds.remove(column.id); columnScrolls.remove(column.id) },
                            onScrollState = { columnScrolls[column.id] = it },
                            onCardBounds = { id, rect -> cardBounds[id] = rect }, onCardDispose = { cardBounds.remove(it) },
                            onCardDragStart = { id, point -> dragFocus.requestFocus(); updateCardDrag(id, point) },
                            onCardDragUpdate = { id, point -> if (cardDrag?.id == id) updateCardDrag(id, point) },
                            onCardDragEnd = { id ->
                                val current = cardDrag
                                if (current?.id == id && current.targetColumnId != null) {
                                    onIntent(BoardIntent.MoveCard(id, current.targetColumnId, current.beforeCardId))
                                }
                                cardDrag = null
                            }, onCardDragCancel = { cardDrag = null })
                    }
                }
                SubmitField(placeholder = "+ Колонка", onSubmit = { onIntent(BoardIntent.AddColumn(it)) }, modifier = Modifier.width(AssisterSizes.Desktop.column))
            }
        }
    }
}

private data class ColumnDrag(val id: String, val target: Int, val valid: Boolean, val point: Offset)
private data class CardDrag(val id: String, val point: Offset, val targetColumnId: String?, val beforeCardId: String?)

internal fun moveColumn(columns: List<ColumnItem>, id: String, target: Int): BoardIntent.MoveColumn? {
    val from = columns.indexOfFirst { it.id == id && it.isCustom }
    if (from < 0 || target !in columns.indices || from == target) return null
    val rest = columns.filterNot { it.id == id }
    return BoardIntent.MoveColumn(id, rest.getOrNull(target)?.id)
}

@Composable
private fun BoardColumn(column: ColumnItem, columns: List<ColumnItem>, onIntent: (BoardIntent) -> Unit, renaming: Boolean, renameFailed: Boolean,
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
        modifier = Modifier.width(AssisterSizes.Desktop.column).fillMaxHeight().onGloballyPositioned { onColumnBounds(it.boundsInRoot()) }
            .then(if (isDragTarget) Modifier.border(AssisterSizes.Stroke.hairline, colors.accent, AssisterTheme.shapes.item) else Modifier)
            .verticalScroll(verticalScroll),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs),
    ) {
        ColumnHeader(column, onIntent, renaming, renameFailed, deleting, deleteFailed, moving, moveFailed, canMoveLeft, canMoveRight, onMove, onDragStart, onDragUpdate, onDragEnd, onDragCancel)
        column.progress?.let { progress ->
            Box(Modifier.fillMaxWidth().padding(horizontal = AssisterSpacing.columnInset).padding(bottom = AssisterSpacing.xs)) {
                Box(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.progress).background(colors.track)
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }) {
                    Box(Modifier.fillMaxWidth(progress).height(AssisterSizes.Stroke.progress).background(colors.accent))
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
private fun ColumnHeader(column: ColumnItem, onIntent: (BoardIntent) -> Unit, renaming: Boolean, renameFailed: Boolean,
    deleting: Boolean, deleteFailed: Boolean, moving: Boolean, moveFailed: Boolean, canMoveLeft: Boolean, canMoveRight: Boolean,
    onMove: (Int) -> Unit, onDragStart: (Offset) -> Unit, onDragUpdate: (Offset) -> Unit, onDragEnd: () -> Unit, onDragCancel: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var attemptedDelete by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf(column.title) }
    var requestFocus by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val currentDragStart by rememberUpdatedState(onDragStart)
    val currentDragUpdate by rememberUpdatedState(onDragUpdate)
    val currentDragEnd by rememberUpdatedState(onDragEnd)
    val currentDragCancel by rememberUpdatedState(onDragCancel)
    var titleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dragPoint by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(column.title, submitted) {
        if (editing && submitted && title.trim() == column.title) { editing = false; submitted = false }
    }
    Column {
        Row(
            Modifier.fillMaxWidth().height(if (editing) AssisterSizes.Desktop.projectInputHeight else AssisterSizes.Desktop.navItem)
                .padding(horizontal = AssisterSpacing.columnInset), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (editing) {
                AssisterTextField(title, { title = it; submitted = false }, "Название колонки", {
                    val trimmed = title.trim()
                    when {
                        trimmed.isEmpty() || renaming -> Unit
                        trimmed == column.title -> { editing = false; submitted = false }
                        else -> { submitted = true; onIntent(BoardIntent.RenameColumn(column.id, trimmed)) }
                    }
                }, Modifier.weight(1f).focusRequester(focusRequester).onPreviewKeyEvent { event ->
                    if (!renaming && event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                        editing = false; submitted = false; true
                    } else false
                })
                LaunchedEffect(requestFocus) { if (requestFocus) { focusRequester.requestFocus(); requestFocus = false } }
            } else {
                Text(column.title.uppercase(), style = typography.columnTitle, color = colors.textSecondary,
                    modifier = Modifier.weight(1f).onGloballyPositioned { titleCoordinates = it }
                        .then(if (column.isCustom && !moving && !deleting && !renaming) Modifier.pointerInput(column.id) {
                            detectDragGestures(onDragStart = { offset ->
                                titleCoordinates?.let { coordinates -> dragPoint = coordinates.localToRoot(offset); currentDragStart(dragPoint) }
                            }, onDrag = { change, _ ->
                                change.consume()
                                titleCoordinates?.let { coordinates -> dragPoint = coordinates.localToRoot(change.position); currentDragUpdate(dragPoint) }
                            },
                                onDragEnd = { currentDragEnd() }, onDragCancel = { currentDragCancel() })
                        } else Modifier), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(column.counter, style = typography.meta, color = colors.textMuted, modifier = Modifier.padding(start = AssisterSpacing.xs))
            Box {
                Box(Modifier.width(AssisterSizes.Desktop.navItem).height(AssisterSizes.Desktop.navItem)
                    .semantics { contentDescription = "Действия колонки ${column.title}" }
                    .clickable(enabled = !editing && !renaming && !deleting && !moving) { menuExpanded = true }, contentAlignment = Alignment.Center) {
                    Text("⋮", style = typography.body, color = colors.textMuted)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = colors.surfaceRaised) {
                    DropdownMenuItem(text = { Text("Переименовать", color = colors.textPrimary) }, onClick = {
                        menuExpanded = false; title = column.title; submitted = false; editing = true; requestFocus = true
                    })
                    if (column.isCustom) {
                        DropdownMenuItem(text = { Text("Влево", color = colors.textPrimary) }, enabled = canMoveLeft, onClick = { menuExpanded = false; onMove(-1) })
                        DropdownMenuItem(text = { Text("Вправо", color = colors.textPrimary) }, enabled = canMoveRight, onClick = { menuExpanded = false; onMove(1) })
                    }
                    if (column.isCustom) DropdownMenuItem(text = { Text("Удалить", color = colors.danger) }, onClick = {
                        menuExpanded = false; attemptedDelete = false; confirmDelete = true
                    })
                }
            }
        }
        if (moveFailed && !moving) Text("Не удалось переместить колонку. Попробуйте ещё раз.", style = typography.caption, color = colors.danger,
            modifier = Modifier.padding(horizontal = AssisterSpacing.columnInset))
        if (editing && submitted && renameFailed && !renaming) {
            Text("Не удалось переименовать. Попробуйте ещё раз.", style = typography.caption, color = colors.danger,
                modifier = Modifier.padding(horizontal = AssisterSpacing.columnInset))
        }
    }
    if (confirmDelete) {
        Dialog(onDismissRequest = { if (!deleting) confirmDelete = false },
            properties = DialogProperties(dismissOnBackPress = !deleting, dismissOnClickOutside = !deleting)) {
            Column(Modifier.width(AssisterSizes.Desktop.cardPanel).background(colors.surfaceRaised, AssisterTheme.shapes.dialog)
                .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.dialog)
                .padding(AssisterSpacing.xxl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xl)) {
                Text("Удалить колонку?", style = typography.screenTitle, color = colors.textPrimary)
                Text("Карточки из колонки «${column.title}» будут перенесены в «Позже».", style = typography.body, color = colors.textSecondary)
                if (attemptedDelete && deleteFailed && !deleting) Text("Не удалось удалить колонку. Проверьте, доступна ли колонка «Позже», и попробуйте ещё раз.", style = typography.caption, color = colors.danger)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    Text("Отмена", Modifier.clickable(enabled = !deleting) { confirmDelete = false }.padding(AssisterSpacing.s), style = typography.body, color = colors.textPrimary)
                    Spacer(Modifier.width(AssisterSpacing.s))
                    Text("Удалить", Modifier.background(colors.danger, AssisterTheme.shapes.control)
                        .clickable(enabled = !deleting) { attemptedDelete = true; onIntent(BoardIntent.DeleteColumn(column.id)) }
                        .padding(AssisterSpacing.s), style = typography.bodyStrong, color = colors.onAccent)
                }
            }
        }
    }
}

@Composable
private fun AddCardControl(columnTitle: String, addRequest: Int, onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var requestFocus by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(addRequest) { if (addRequest != 0) { expanded = true; requestFocus = true } }
    if (expanded) {
        AssisterTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = "+ карточка",
            onSubmit = {
                if (text.isNotBlank()) {
                    onSubmit(text.trim())
                    text = ""
                    expanded = false
                    onDismiss()
                }
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onPreviewKeyEvent { event ->
                if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) { expanded = false; onDismiss(); true } else false
            },
        )
        LaunchedEffect(requestFocus) {
            if (requestFocus) { focusRequester.requestFocus(); requestFocus = false }
        }
    } else {
        Box(Modifier.fillMaxWidth().height(AssisterSizes.Desktop.navItem)
            .semantics { contentDescription = "Добавить карточку в $columnTitle" }
            .clickable(role = Role.Button) { expanded = true; requestFocus = true }
            .padding(horizontal = AssisterSpacing.s), contentAlignment = Alignment.CenterStart) {
            Text("+ карточка", style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
        }
    }
}

@Composable
private fun CardInsertionMarker() {
    Box(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.progress).background(AssisterTheme.colors.accent)
        .semantics { contentDescription = "Место вставки карточки" })
}

@Composable
private fun BoardCard(card: CardItem, columns: List<ColumnItem>, currentColumnId: String, onIntent: (BoardIntent) -> Unit, selected: Boolean, dragging: Boolean, moving: Boolean, moveFailed: Boolean,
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
            .border(AssisterSizes.Stroke.hairline, if (selected) colors.accent else colors.borderDefault, shape)
            .semantics { this.selected = selected }
            .padding(AssisterSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        verticalAlignment = Alignment.Top,
    ) {
        AssisterCheckbox(
            checked = card.isDone,
            enabled = !card.statusSaving,
            onCheckedChange = { onIntent(BoardIntent.SetCardDone(card.id, it)) },
            modifier = Modifier.padding(top = AssisterSizes.Stroke.progress),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = card.title,
                modifier = Modifier.fillMaxWidth().onGloballyPositioned { titleCoordinates = it }
                    .clickable(role = Role.Button) { onIntent(BoardIntent.OpenCard(card.id)) }
                    .then(if (!moving) Modifier.pointerInput(card.id) {
                        detectDragGestures(onDragStart = { offset -> titleCoordinates?.let { currentStart(it.localToRoot(offset)) } },
                            onDrag = { change, _ -> change.consume(); titleCoordinates?.let { currentUpdate(it.localToRoot(change.position)) } },
                            onDragEnd = { currentEnd() }, onDragCancel = { currentCancel() })
                    } else Modifier),
                style = AssisterTheme.typography.listTitle,
                color = if (card.isDone) colors.textDone else colors.textPrimary,
                textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None,
            )
            card.deadline?.let { date ->
                Text("до ${displayDeadline(date)}" + if (card.isOverdue) " · просрочено" else "",
                    style = AssisterTheme.typography.caption, color = if (card.isOverdue) colors.danger else colors.textMuted)
            }
            if (card.checklistTotal > 0) Text("[${card.checklistDone}/${card.checklistTotal}]", style = AssisterTheme.typography.caption, color = colors.textMuted)
            if (card.commentCount > 0) Text("${card.commentCount} комм", style = AssisterTheme.typography.caption, color = colors.textMuted)
            if (card.statusError) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
            if (moveFailed && !moving) Text("Не удалось переместить карточку. Попробуйте ещё раз.",
                style = AssisterTheme.typography.caption, color = colors.danger)
        }
        Box {
            Box(Modifier.width(AssisterSizes.Desktop.navItem).height(AssisterSizes.Desktop.navItem)
                .semantics { contentDescription = "Переместить карточку ${card.title}" }
                .clickable(enabled = !moving && columns.any { it.id != currentColumnId }, role = Role.Button) { moveMenuOpen = true },
                contentAlignment = Alignment.Center) {
                Text("⋮", style = AssisterTheme.typography.body, color = colors.textMuted)
            }
            DropdownMenu(expanded = moveMenuOpen, onDismissRequest = { moveMenuOpen = false }, containerColor = colors.surfaceRaised) {
                columns.filter { it.id != currentColumnId }.forEach { target ->
                    DropdownMenuItem(text = { Text(target.title, color = colors.textPrimary) }, onClick = {
                        moveMenuOpen = false
                        onIntent(BoardIntent.MoveCard(card.id, target.id, null))
                    })
                }
            }
        }
    }
}

/** Поле ввода, которое отправляет непустой текст и очищается. Текст поля — локальное состояние UI. */
@Composable
private fun SubmitField(placeholder: String, onSubmit: (String) -> Unit, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    AssisterTextField(
        value = text,
        onValueChange = { text = it },
        placeholder = placeholder,
        onSubmit = {
            if (text.isNotBlank()) {
                onSubmit(text.trim())
                text = ""
            }
        },
        modifier = modifier,
    )
}
