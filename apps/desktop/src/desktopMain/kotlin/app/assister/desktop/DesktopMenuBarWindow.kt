package app.assister.desktop

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import app.assister.board.api.BoardUiState
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterTheme
import app.assister.core.ui.theme.ShortcutLabels

/** Точка щелчка по значку в строке меню, от которой открывается меню. */
internal data class MenuBarClick(val x: Int, val y: Int)

@Composable
internal fun DesktopMenuBarWindow(position: MenuBarClick, state: BoardUiState, shortcuts: ShortcutLabels, onQuickAdd: () -> Unit, onVoice: () -> Unit, onOpen: () -> Unit, onSettings: () -> Unit, onQuit: () -> Unit, onDismiss: () -> Unit, hotKeyAvailable: Boolean) {
    val windowState = rememberWindowState(
        width = AssisterSizes.Desktop.menuBarWidth,
        height = AssisterSizes.Desktop.menuBarHeight,
        position = WindowPosition.Absolute(position.x.dp, position.y.dp),
    )
    Window(onCloseRequest = onDismiss, state = windowState, undecorated = true, transparent = true, alwaysOnTop = true, resizable = false) {
        AssisterTheme(formFactor = AssisterFormFactor.Desktop, shortcuts = shortcuts) { MenuContent(state, onQuickAdd, onVoice, onOpen, onSettings, onQuit, hotKeyAvailable) }
    }
}
