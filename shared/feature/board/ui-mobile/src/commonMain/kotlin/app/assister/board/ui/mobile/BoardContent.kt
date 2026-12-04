package app.assister.board.ui.mobile

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import app.assister.board.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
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
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.components.cardMetaParts
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.core.ui.theme.AssisterRadius
import kotlinx.coroutines.delay

@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun BoardContent(component: BoardComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    // Системное «назад» сначала закрывает открытую карточку; когда можно закрыть, решает компонент.
    BackHandler(enabled = (state as? BoardUiState.Content)?.selectedCard != null) { component.onIntent(BoardIntent.Back) }
    BoardScreen(
        state, component::onIntent,
        onProjects = { component.onIntent(BoardIntent.ShowProjectList) },
        onSearch = { component.onIntent(BoardIntent.ShowSearch) },
        onQuickAdd = { component.onIntent(BoardIntent.ShowQuickAdd) },
        onCommentVoice = { draft, onText -> component.onIntent(BoardIntent.DictateComment(draft, onText)) },
        modifier = modifier,
    )
}

@Composable
internal fun BoardScreen(state: BoardUiState, onIntent: (BoardIntent) -> Unit, onProjects: () -> Unit, onSearch: () -> Unit, onQuickAdd: () -> Unit, onCommentVoice: ((String, (String) -> Unit) -> Unit)? = null, modifier: Modifier = Modifier) {
    val undo = (state as? BoardUiState.Content)?.undoNotice
    LaunchedEffect(undo?.id, undo?.busy, undo?.error) {
        if (undo != null && !undo.busy) { delay(8_000); onIntent(BoardIntent.DismissUndo(undo.id)) }
    }
    val columnStates = rememberSaveableStateHolder()
    val boardState = (state as? BoardUiState.Content)?.board
    var selectedId by rememberSaveable(boardState?.projectId) { mutableStateOf(boardState?.columns?.firstOrNull()?.id) }
    val selectedCard = (state as? BoardUiState.Content)?.selectedCard
    if (selectedCard != null) {
        CardScreen(selectedCard, onIntent, modifier, undo, onCommentVoice)
        return
    }
    val colors = AssisterTheme.colors
    Box(modifier.background(colors.bgBase)) {
        when (state) {
            BoardUiState.Loading -> AssisterStateMessage("Загрузка проектов…", Modifier.align(Alignment.Center))
            BoardUiState.ProjectsError -> AssisterStateMessage("Не удалось загрузить проекты", Modifier.align(Alignment.Center)) { onIntent(BoardIntent.RetryProjects) }
            is BoardUiState.Content -> {
                val board = state.board
                if (board == null) {
                    AssisterStateMessage(if (state.boardLoading) "Загрузка доски…" else if (state.boardError) "Не удалось загрузить доску" else "Проект недоступен", Modifier.align(Alignment.Center), onRetry = if (state.boardError) ({ onIntent(BoardIntent.RetryBoard) }) else null)
                } else {
                    val selected = board.columns.firstOrNull { it.id == selectedId } ?: board.columns.firstOrNull()
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().padding(start = AssisterSpacing.xl, top = AssisterSpacing.toast), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget).clickable(onClick = onProjects), verticalArrangement = Arrangement.Center) {
                                Text("${board.projectName} ▾", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary, maxLines = 1)
                                Text("${state.weekLabel} · ${board.progressLabel} · ${state.timeUntilClose}", style = AssisterTheme.typography.meta, color = colors.textSecondary, maxLines = 1)
                            }
                            BoardHeaderButton("Поиск", "⌕", onSearch)
                            BoardHeaderButton("Быстро добавить", "+", onQuickAdd)
                        }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = AssisterSpacing.s)) {
                            board.columns.forEach { column ->
                                val active = selected?.id == column.id
                                Column(Modifier.height(AssisterSizes.Android.touchTarget).selectable(selected = active, role = Role.Tab) { selectedId = column.id }.padding(horizontal = AssisterSpacing.m), verticalArrangement = Arrangement.Bottom) {
                                    Text("${column.title}  ${column.counter}", Modifier.padding(bottom = AssisterSpacing.s), style = AssisterTheme.typography.bodyStrong, color = if (active) colors.textPrimary else colors.textSecondary, maxLines = 1)
                                    Box(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.progress).background(if (active) colors.accent else colors.bgBase))
                                }
                            }
                        }
                        val progress = board.columns.firstOrNull { it.progress != null }?.progress ?: 0f
                        Box(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.progress).background(colors.borderDefault)) {
                            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(colors.accent))
                        }
                        if (state.boardError) AssisterStateMessage("Не удалось обновить доску", onRetry = { onIntent(BoardIntent.RetryBoard) })
                        if (selected == null) AssisterStateMessage("Нет колонок") else columnStates.SaveableStateProvider(selected.id) {
                            BoardColumn(selected, board.columns, state.hideCompleted, state.movingCardIds, state.moveFailedCardIds, onIntent, Modifier.weight(1f))
                        }
                    }

                }
                state.undoNotice?.let { notice ->
                    AssisterUndoNotice(notice.message, { onIntent(BoardIntent.Undo(notice.id)) }, Modifier.align(Alignment.BottomCenter).padding(AssisterSpacing.xl), notice.destination, notice.busy, notice.error)
                }
            }
        }
    }
}

@Composable
private fun BoardHeaderButton(description: String, text: String, onClick: () -> Unit) {
    Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = description }.clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, style = AssisterTheme.typography.screenTitle, color = AssisterTheme.colors.textPrimary)
    }
}

// A position is expressed as the card before which the item is inserted, or null for the end.
private fun nextCardAfter(cards: List<CardItem>, movingId: String, targetId: String): String? {
    val remaining = cards.filterNot { it.id == movingId }
    val index = remaining.indexOfFirst { it.id == targetId }
    return if (index < 0) null else remaining.getOrNull(index + 1)?.id
}

@Composable
private fun BoardColumn(column: ColumnItem, columns: List<ColumnItem>, hideCompleted: Boolean, movingIds: Set<String>, failedIds: Set<String>, onIntent: (BoardIntent) -> Unit, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(!hideCompleted) }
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
                BoardCard(card, column, columns, group, movingIds.contains(card.id), failedIds.contains(card.id), draggedId == card.id,
                    onIntent, onBounds = { bounds[card.id] = it },
                    onStart = { draggedId = card.id; point = it }, onUpdate = { point = it },
                    onEnd = { finishDrag() }, onCancel = { draggedId = null })
            }
        }
        cardItems(open)
        if (open.isEmpty() && done.isEmpty()) item { AssisterStateMessage("Нет карточек", Modifier.fillMaxWidth().padding(AssisterSpacing.xl)) }
        if (done.isNotEmpty()) {
            item(key = "done-header") {
                Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).clickable { expanded = !expanded }.padding(horizontal = AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
                    Text("Выполнено · ${done.size}", Modifier.weight(1f), style = AssisterTheme.typography.body, color = AssisterTheme.colors.textSecondary)
                    Text(if (expanded) "скрыть" else "показать", style = AssisterTheme.typography.meta, color = AssisterTheme.colors.textSecondary)
                }
            }
            if (expanded) cardItems(done)
        }
    }
}

@Composable
private fun BoardCard(card: CardItem, column: ColumnItem, columns: List<ColumnItem>, group: List<CardItem>, moving: Boolean, moveFailed: Boolean, dragging: Boolean,
    onIntent: (BoardIntent) -> Unit, onBounds: (Rect) -> Unit, onStart: (Offset) -> Unit, onUpdate: (Offset) -> Unit, onEnd: () -> Unit, onCancel: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentStart by rememberUpdatedState(onStart)
    val currentUpdate by rememberUpdatedState(onUpdate)
    val currentEnd by rememberUpdatedState(onEnd)
    val currentCancel by rememberUpdatedState(onCancel)
    val index = group.indexOfFirst { it.id == card.id }
    val colors = AssisterTheme.colors
    Row(Modifier.fillMaxWidth().onGloballyPositioned { onBounds(it.boundsInRoot()) }.alpha(if (dragging) 0.5f else 1f).heightIn(min = AssisterSizes.Android.projectRow), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Выполнено: ${card.title}" }.toggleable(card.isDone, enabled = !card.statusSaving, role = Role.Checkbox) { onIntent(BoardIntent.SetCardDone(card.id, it)) }, contentAlignment = Alignment.Center) {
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
        Column(Modifier.weight(1f).onGloballyPositioned { coordinates = it }.clickable { onIntent(BoardIntent.OpenCard(card.id)) }
            .then(if (!moving) Modifier.pointerInput(card.id) {
                detectDragGesturesAfterLongPress(onDragStart = { offset -> coordinates?.let { currentStart(it.localToRoot(offset)) } },
                    onDrag = { change, _ -> change.consume(); coordinates?.let { currentUpdate(it.localToRoot(change.position)) } },
                    onDragEnd = { currentEnd() }, onDragCancel = { currentCancel() })
            } else Modifier).padding(vertical = AssisterSpacing.s, horizontal = AssisterSpacing.xs)) {
            Text(card.title, style = AssisterTheme.typography.body, color = if (card.isDone) colors.textDone else colors.textPrimary, textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None)
            AssisterCardMeta(cardMetaParts(card.deadline?.let(::displayDeadline), card.isOverdue, card.isDone, card.checklistDone, card.checklistTotal, card.commentCount, card.carryCount), card.isDone)
            if (card.statusError) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
            if (moveFailed && !moving) Text("Не удалось переместить карточку. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
        }
        Box {
            Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Переместить карточку ${card.title}" }
                .clickable(enabled = !moving && (group.size > 1 || columns.any { it.id != column.id }), role = Role.Button) { menuOpen = true }, contentAlignment = Alignment.Center) {
                Text("⋮", style = AssisterTheme.typography.body, color = colors.textSecondary)
            }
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
