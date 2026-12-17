package app.assister.board.ui.mobile

import app.assister.board.ui.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.drawscope.Stroke
import app.assister.board.api.*
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.UndoNoticeItem
import app.assister.board.ui.preview.previewBoard
import app.assister.board.ui.preview.previewBoardState
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.preview.AssisterMobilePreview
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf

@Composable
private fun ColumnTabs(selectedIndex: Int, projectId: String, content: @Composable () -> Unit) {
    val scroll = key(projectId) { rememberScrollState() }
    var selectedCenter by remember(projectId, selectedIndex) { mutableStateOf<Int?>(null) }
    val viewport = scroll.viewportSize
    LaunchedEffect(scroll, selectedIndex, selectedCenter, viewport, scroll.maxValue) {
        val center = selectedCenter ?: return@LaunchedEffect
        if (viewport > 0) scroll.animateScrollTo((center - viewport / 2).coerceIn(0, scroll.maxValue))
    }
    Layout(
        content = content,
        modifier = Modifier.fillMaxWidth().horizontalScroll(scroll),
        measurePolicy = { measurables, constraints ->
            val padding = AssisterSpacing.s.roundToPx()
            val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val tabs = measurables.map { it.measure(childConstraints) }
            val width = tabs.sumOf { it.width } + 2 * padding
            val height = tabs.maxOfOrNull { it.height } ?: 0
            layout(width.coerceAtLeast(constraints.minWidth), height.coerceAtLeast(constraints.minHeight)) {
                var left = padding
                tabs.forEachIndexed { index, tab ->
                    if (index == selectedIndex) selectedCenter = left + tab.width / 2
                    tab.placeRelative(left, 0)
                    left += tab.width
                }
            }
        },
    )
}

@Composable
internal fun BoardScreen(
    state: BoardUiState,
    onIntent: (BoardIntent) -> Unit,
    onProjects: () -> Unit,
    onSearch: () -> Unit,
    onQuickAdd: () -> Unit,
    onCommentVoice: ((String, (String) -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val undo = (state as? BoardUiState.Content)?.undoNotice
    LaunchedEffect(undo?.id, undo?.busy, undo?.error) {
        if (undo != null && !undo.busy) {
            delay(8_000); onIntent(BoardIntent.DismissUndo(undo.id))
        }
    }
    val columnStates = rememberSaveableStateHolder()
    val boardState = (state as? BoardUiState.Content)?.board
    val columnCount by rememberUpdatedState(boardState?.columns?.size ?: 0)
    // Страница — выбранная колонка; у каждого проекта своя, поэтому состояние пересоздаётся при смене проекта.
    val pagerState = key(boardState?.projectId) { rememberPagerState { columnCount } }
    val scope = rememberCoroutineScope()
    val selectedCard = (state as? BoardUiState.Content)?.selectedCard
    if (selectedCard != null) {
        CardScreen(selectedCard, onIntent, modifier, undo, onCommentVoice)
        return
    }
    val colors = AssisterTheme.colors
    Box(modifier.background(colors.bgBase)) {
        when (state) {
            BoardUiState.Loading -> AssisterStateMessage(
                message = "Загрузка проектов…",
                modifier = Modifier.align(Alignment.Center),
            )

            BoardUiState.ProjectsError -> AssisterStateMessage(
                message = "Не удалось загрузить проекты",
                modifier = Modifier.align(Alignment.Center),
                onRetry = { onIntent(BoardIntent.RetryProjects) },
            )

            is BoardUiState.Content -> {
                val board = state.board
                if (board == null) {
                    AssisterStateMessage(
                        message = if (state.boardLoading) "Загрузка доски…" else if (state.boardError) "Не удалось загрузить доску" else "Проект недоступен",
                        modifier = Modifier.align(Alignment.Center),
                        onRetry = if (state.boardError) ({ onIntent(BoardIntent.RetryBoard) }) else null,
                    )
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .padding(start = AssisterSpacing.xl, top = AssisterSpacing.toast),
                            verticalAlignment = Alignment.CenterVertically,
                            content = {
                                Column(
                                    modifier = Modifier.weight(1f)
                                        .heightIn(min = AssisterSizes.Android.touchTarget)
                                        .clickable(onClick = onProjects),
                                    verticalArrangement = Arrangement.Center,
                                    content = {
                                        Text(
                                            text = "${board.projectName} ▾",
                                            style = AssisterTheme.typography.screenTitle,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                        )
                                    },
                                )
                                BoardHeaderButton("Поиск", "⌕", onSearch)
                                BoardHeaderButton("Быстро добавить", "+", onQuickAdd)
                            },
                        )
                        Text(
                            text = "${state.weekLabel} · ${board.progressLabel} · ${state.timeUntilClose}",
                            modifier = Modifier.padding(horizontal = AssisterSpacing.xl),
                            style = AssisterTheme.typography.meta,
                            color = colors.textSecondary,
                            maxLines = 2,
                        )
                        ColumnTabs(
                            selectedIndex = pagerState.currentPage,
                            projectId = board.projectId,
                            content = {
                                board.columns.forEachIndexed { index, column ->
                                    val active = pagerState.currentPage == index
                                    Column(
                                        modifier = Modifier
                                            .heightIn(min = AssisterSizes.Android.touchTarget)
                                            .selectable(
                                                selected = active,
                                                role = Role.Tab,
                                                onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                                            )
                                            .padding(horizontal = AssisterSpacing.m),
                                        verticalArrangement = Arrangement.Bottom,
                                        content = {
                                            Text(
                                                text = "${column.title}  ${column.counter}",
                                                modifier = Modifier.padding(bottom = AssisterSpacing.s),
                                                style = AssisterTheme.typography.bodyStrong,
                                                color = if (active) colors.accent else colors.textSecondary,
                                                maxLines = 1,
                                            )
                                            Box(
                                                Modifier.fillMaxWidth()
                                                    .height(AssisterSizes.Stroke.progress)
                                                    .background(if (active) colors.accent else colors.bgBase)
                                            )
                                        },
                                    )
                                }
                            },
                        )
                        val selectedColumn = board.columns.getOrNull(pagerState.currentPage)
                        val cards = selectedColumn?.allCards.orEmpty()
                        val progress by animateFloatAsState(
                            targetValue = if (cards.isEmpty()) 0f else cards.count { it.isDone }.toFloat() / cards.size,
                            label = "Прогресс колонки",
                        )
                        AnimatedVisibility(visible = cards.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                            Box(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.progress).background(colors.borderDefault)) {
                                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(colors.accent))
                            }
                        }
                        if (state.boardError) AssisterStateMessage(
                            message = "Не удалось обновить доску",
                            onRetry = { onIntent(BoardIntent.RetryBoard) },
                        )
                        if (board.columns.isEmpty()) AssisterStateMessage("Нет колонок") else HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f),
                            key = { board.columns[it].id },
                            verticalAlignment = Alignment.Top,
                            pageContent = { page ->
                                val column = board.columns[page]
                                columnStates.SaveableStateProvider(column.id) {
                                    BoardColumn(
                                        column = column,
                                        columns = board.columns,
                                        hideCompleted = state.hideCompleted,
                                        movingIds = state.movingCardIds,
                                        failedIds = state.moveFailedCardIds,
                                        onIntent = onIntent,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            },
                        )
                    }

                }
                state.undoNotice?.let { notice ->
                    AssisterUndoNotice(
                        message = notice.message,
                        onUndo = { onIntent(BoardIntent.Undo(notice.id)) },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(AssisterSpacing.xl),
                        destination = notice.destination,
                        busy = notice.busy,
                        error = notice.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun BoardScreenPreview(state: BoardUiState) {
    AssisterMobilePreview { BoardScreen(state, {}, {}, {}, {}, modifier = Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Доска", widthDp = 412, heightDp = 915)
private fun BoardScreen_ContentPreview() = BoardScreenPreview(previewBoardState)

@Composable
@Preview(name = "Загрузка проектов", widthDp = 412, heightDp = 915)
private fun BoardScreen_LoadingPreview() = BoardScreenPreview(BoardUiState.Loading)

@Composable
@Preview(name = "Ошибка проектов", widthDp = 412, heightDp = 915)
private fun BoardScreen_ProjectsErrorPreview() = BoardScreenPreview(BoardUiState.ProjectsError)

@Composable
@Preview(name = "Загрузка доски", widthDp = 412, heightDp = 915)
private fun BoardScreen_BoardLoadingPreview() =
    BoardScreenPreview(previewBoardState.copy(board = null, boardLoading = true))

@Composable
@Preview(name = "Ошибка доски", widthDp = 412, heightDp = 915)
private fun BoardScreen_BoardErrorPreview() =
    BoardScreenPreview(previewBoardState.copy(board = null, boardError = true))

@Composable
@Preview(name = "Ошибка обновления доски", widthDp = 412, heightDp = 915)
private fun BoardScreen_RefreshErrorPreview() =
    BoardScreenPreview(previewBoardState.copy(boardError = true))

@Composable
@Preview(name = "Проект недоступен", widthDp = 412, heightDp = 915)
private fun BoardScreen_NoBoardPreview() = BoardScreenPreview(previewBoardState.copy(board = null))

@Composable
@Preview(name = "Нет колонок", widthDp = 412, heightDp = 915)
private fun BoardScreen_NoColumnsPreview() =
    BoardScreenPreview(previewBoardState.copy(board = previewBoard.copy(columns = persistentListOf())))

@Composable
@Preview(name = "Скрыты выполненные, перенос", widthDp = 412, heightDp = 915)
private fun BoardScreen_HiddenDonePreview() = BoardScreenPreview(
    previewBoardState.copy(
        hideCompleted = true,
        movingCardIds = persistentSetOf("release"),
        moveFailedCardIds = persistentSetOf("tests")
    ),
)

@Composable
@Preview(name = "Отмена действия", widthDp = 412, heightDp = 915)
private fun BoardScreen_UndoPreview() = BoardScreenPreview(
    previewBoardState.copy(
        undoNotice = UndoNoticeItem(
            id = 1,
            message = "Карточка удалена",
            destination = "Текущая неделя",
        )
    )
)

@Composable
@Preview(name = "Открыта карточка", widthDp = 412, heightDp = 915)
private fun BoardScreen_CardPreview() =
    BoardScreenPreview(previewBoardState.copy(selectedCard = previewCardDetails))
