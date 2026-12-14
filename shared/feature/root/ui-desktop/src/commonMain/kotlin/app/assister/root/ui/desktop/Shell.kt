package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.preview.previewRootBoard
import app.assister.week.api.MyWeekIntent

private object ShellDimens {
    val spacingXl = AssisterSpacing.xl
    val spacingL = AssisterSpacing.l
}

@Composable
internal fun Shell(
    state: BoardUiState,
    onIntent: (BoardIntent) -> Unit,
    modifier: Modifier = Modifier,
    archiveSelected: Boolean = false,
    onShowArchive: () -> Unit = {},
    onSearch: (() -> Unit)? = null,
    onVoice: (() -> Unit)? = null,
    onQuickAdd: (() -> Unit)? = null,
    onShowWeekArchive: ((String?) -> Unit)? = null,
    onMoveWeek: ((Int) -> Unit)? = null,
    onMoveArchiveCard: ((Int) -> Unit)? = null,
    onReturnArchiveCard: (() -> Unit)? = null,
    onShowBoard: () -> Unit = {},
    myWeekSelected: Boolean = false,
    onShowMyWeek: () -> Unit = {},
    onMyWeekIntent: ((MyWeekIntent) -> Unit)? = null,
    inboxSelected: Boolean = false,
    inboxOpenCount: Int? = null,
    onShowInbox: () -> Unit = {},
    settingsSelected: Boolean = false,
    onShowSettings: () -> Unit = {},
    summarySync: app.assister.sync.api.SyncComponent? = null,
    syncStatus: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = AssisterTheme.colors
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Column(
        modifier = modifier.background(colors.bgBase).onPreviewKeyEvent { event ->
            val contentState = state as? BoardUiState.Content
            if (event.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && event.isMetaPressed && event.key == androidx.compose.ui.input.key.Key.Comma && !event.isCtrlPressed && !event.isAltPressed && !event.isShiftPressed) { onShowSettings(); true }
            else if (contentState?.projectDialogOpen == true) false
            else myWeekShortcut(event, onMyWeekIntent) || weekArchiveShortcut(event, onMoveWeek, onMoveArchiveCard, onReturnArchiveCard) || commandShortcut(event, onSearch, onVoice, onQuickAdd) || (contentState != null && projectShortcut(event, contentState, onIntent))
        }.focusRequester(focusRequester).focusable(),
        content = {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Sidebar(
                    state = state,
                    onIntent = onIntent,
                    archiveSelected = archiveSelected,
                    onShowArchive = onShowArchive,
                    myWeekSelected = myWeekSelected,
                    onShowMyWeek = onShowMyWeek,
                    inboxSelected = inboxSelected,
                    inboxOpenCount = inboxOpenCount,
                    onShowInbox = onShowInbox,
                    settingsSelected = settingsSelected,
                    onShowSettings = onShowSettings,
                )
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (!inboxSelected && !settingsSelected) {
                        val projectName = (state as? BoardUiState.Content)?.projects?.firstOrNull { it.isSelected }?.name
                        val hint = if (projectName != null && !archiveSelected) {
                            "Найти или скомандовать: «добавь … в проект $projectName на следующую неделю»"
                        } else "Найти или скомандовать…"
                        CommandBar(hint, onSearch, onVoice, Modifier.fillMaxWidth().padding(start = ShellDimens.spacingXl, end = ShellDimens.spacingXl, top = ShellDimens.spacingL))
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                }
            }
            val hints = when {
                inboxSelected -> "↓ — к списку · J/K — выбрать · M — разобрать · X — выполнить"
                myWeekSelected -> "↑↓ — выбрать · ↵ — открыть в проекте"
                else -> statusHints(state, archiveSelected)
            }
            Status(hints, Modifier.fillMaxWidth(), syncStatus)
        },
    )
    if (state is BoardUiState.Content && state.projectDialogOpen) {
        NewProjectDialog(state, onIntent)
    } else if (state is BoardUiState.Content) {
        state.weekSummary?.let { summary ->
            WeekSummaryDialog(
                sync = summarySync,
                summary = summary,
                onOpenArchive = onShowWeekArchive?.let { open -> {
                    onIntent(BoardIntent.DismissWeekSummary(summary.weekStart))
                    open(summary.weekStart)
                } },
                onDismiss = {
                    onIntent(BoardIntent.DismissWeekSummary(summary.weekStart))
                    onShowBoard()
                },
            )
        }
    }
}

@Composable
@Preview(name = "Панели навигации и поиска", widthDp = 1100, heightDp = 700)
private fun Shell_BoardPreview() {
    AssisterPreview(padding = 0.dp) {
        Shell(previewRootBoard, {}, Modifier.fillMaxSize(), onSearch = {}) {
            AssisterStateMessage("Рабочая область", Modifier.fillMaxSize())
        }
    }
}

@Composable
@Preview(name = "Раздел Входящие", widthDp = 1100, heightDp = 700)
private fun Shell_InboxPreview() {
    AssisterPreview(padding = 0.dp) {
        Shell(previewRootBoard, {}, Modifier.fillMaxSize(), inboxSelected = true, inboxOpenCount = 2) {
            AssisterStateMessage("Рабочая область", Modifier.fillMaxSize())
        }
    }
}

@Composable
@Preview(name = "Раздел Моя неделя", widthDp = 1100, heightDp = 700)
private fun Shell_MyWeekPreview() {
    AssisterPreview(padding = 0.dp) {
        Shell(previewRootBoard, {}, Modifier.fillMaxSize(), myWeekSelected = true) {
            AssisterStateMessage("Рабочая область", Modifier.fillMaxSize())
        }
    }
}

@Composable
@Preview(name = "Раздел Архив", widthDp = 1100, heightDp = 700)
private fun Shell_ArchivePreview() {
    AssisterPreview(padding = 0.dp) {
        Shell(previewRootBoard, {}, Modifier.fillMaxSize(), archiveSelected = true) {
            AssisterStateMessage("Рабочая область", Modifier.fillMaxSize())
        }
    }
}
