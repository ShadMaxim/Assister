package app.assister.board.ui

import androidx.compose.runtime.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.type
import app.assister.board.api.BoardIntent
import app.assister.board.api.UndoNoticeItem

internal fun undoShortcut(event: KeyEvent, notice: UndoNoticeItem?, onIntent: (BoardIntent) -> Unit): Boolean {
    if (notice == null || event.type != KeyEventType.KeyDown || event.key != Key.Z || !event.isMetaPressed || event.isShiftPressed || event.isAltPressed || event.isCtrlPressed) return false
    if (!notice.busy) onIntent(BoardIntent.Undo(notice.id))
    return true
}
