package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.week.api.MyWeekIntent

/** ↑/↓ выбирают строку «Моей недели», Enter открывает её в проекте. */
internal fun myWeekShortcut(event: KeyEvent, onIntent: ((MyWeekIntent) -> Unit)?): Boolean {
    if (onIntent == null || event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed || event.isShiftPressed) return false
    onIntent(when (event.key) {
        Key.DirectionUp -> MyWeekIntent.MoveSelection(-1)
        Key.DirectionDown -> MyWeekIntent.MoveSelection(1)
        Key.Enter, Key.NumPadEnter -> MyWeekIntent.OpenCard()
        else -> return false
    })
    return true
}

internal fun weekArchiveShortcut(
    event: KeyEvent,
    onMoveWeek: ((Int) -> Unit)?,
    onMoveCard: ((Int) -> Unit)? = null,
    onReturnCard: (() -> Unit)? = null,
): Boolean {
    if (onMoveWeek == null || event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed) return false
    if (event.isShiftPressed) {
        if (event.key != Key.R || onReturnCard == null) return false
        onReturnCard()
        return true
    }
    when (event.key) {
        Key.LeftBracket -> onMoveWeek(1)
        Key.RightBracket -> onMoveWeek(-1)
        Key.DirectionUp -> onMoveCard?.invoke(-1) ?: return false
        Key.DirectionDown -> onMoveCard?.invoke(1) ?: return false
        else -> return false
    }
    return true
}

internal fun commandShortcut(event: KeyEvent, onSearch: (() -> Unit)?, onVoice: (() -> Unit)?, onQuickAdd: (() -> Unit)? = null): Boolean {
    if (event.type != KeyEventType.KeyDown || event.isShiftPressed || event.isCtrlPressed) return false
    val action = when {
        event.key == Key.N && event.isMetaPressed && event.isAltPressed -> onQuickAdd
        event.key == Key.K && event.isMetaPressed && !event.isAltPressed -> onSearch
        event.key == Key.Spacebar && event.isAltPressed && !event.isMetaPressed -> onVoice
        else -> null
    } ?: return false
    action()
    return true
}

internal fun projectShortcut(event: KeyEvent, state: BoardUiState.Content, onIntent: (BoardIntent) -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown || !event.isMetaPressed || event.isAltPressed || event.isCtrlPressed || event.isShiftPressed) return false
    val index = when (event.key) {
        Key.One -> 0
        Key.Two -> 1
        Key.Three -> 2
        Key.Four -> 3
        Key.Five -> 4
        else -> return false
    }
    val ordered = state.projects.filter { it.isPinned } + state.projects.filterNot { it.isPinned }
    val project = ordered.getOrNull(index) ?: return false
    onIntent(BoardIntent.SelectProject(project.id))
    return true
}
