package app.assister.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import app.assister.board.api.BoardUiState
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.core.ui.theme.ShortcutLabels

/** Точка щелчка по значку в строке меню, от которой открывается меню. */
internal data class MenuBarClick(val x: Int, val y: Int)

@Composable
internal fun DesktopMenuBarWindow(position: MenuBarClick, state: BoardUiState, shortcuts: ShortcutLabels, onQuickAdd: () -> Unit, onVoice: () -> Unit, onOpen: () -> Unit, onSettings: () -> Unit, onQuit: () -> Unit, onDismiss: () -> Unit) {
    val windowState = rememberWindowState(
        width = AssisterSizes.Desktop.menuBarWidth, height = AssisterSizes.Desktop.menuBarHeight,
        position = WindowPosition.Absolute(position.x.dp, position.y.dp),
    )
    Window(onCloseRequest = onDismiss, state = windowState, undecorated = true, transparent = true, alwaysOnTop = true, resizable = false) {
        AssisterTheme(formFactor = AssisterFormFactor.Desktop, shortcuts = shortcuts) { MenuContent(state, onQuickAdd, onVoice, onOpen, onSettings, onQuit) }
    }
}

@Composable private fun MenuContent(state: BoardUiState, onQuickAdd: () -> Unit, onVoice: () -> Unit, onOpen: () -> Unit, onSettings: () -> Unit, onQuit: () -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val board = state as? BoardUiState.Content
    val cards = board?.board?.columns?.flatMap { it.cards }.orEmpty()
    val open = cards.count { !it.isDone }
    val done = cards.count { it.isDone }
    Column(Modifier.width(AssisterSizes.Desktop.menuBarWidth).height(AssisterSizes.Desktop.menuBarHeight).background(colors.surfaceRaised, AssisterTheme.shapes.popover).padding(AssisterSpacing.columnInset)) {
        Column(Modifier.fillMaxWidth().padding(AssisterSpacing.m), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            Row { Text("Assister", Modifier.weight(1f), style = type.bodyStrong, color = colors.textPrimary); Text("локально", style = type.meta, color = colors.textSecondary) }
            Text("${board?.weekLabel ?: "Текущая неделя"} · $open открыто · $done выполнено", style = type.meta, color = colors.textSecondary)
            Text(board?.timeUntilClose?.takeIf { it.isNotBlank() } ?: "", style = type.meta, color = colors.textMuted)
        }
        HorizontalDivider(color = colors.borderDefault)
        MenuItem("Быстро добавить…", AssisterTheme.shortcuts.quickAdd, onQuickAdd)
        MenuItem("Голосовая команда", "⌥Space", onVoice)
        HorizontalDivider(Modifier.padding(top = AssisterSpacing.s), color = colors.borderDefault)
        Text("БЛИЖАЙШИЕ ДЕДЛАЙНЫ", Modifier.padding(AssisterSpacing.m), style = type.meta, color = colors.textSecondary)
        cards.filter { !it.isDone && it.deadline != null }.sortedBy { it.deadline }.take(4).forEach { card ->
            MenuItem(card.title, card.deadline ?: "") {}
        }
        Spacer(Modifier.weight(1f))
        HorizontalDivider(color = colors.borderDefault)
        MenuItem("Открыть Assister", "⌘O", onOpen)
        MenuItem("Настройки…", "⌘,", onSettings)
        MenuItem("Завершить", "⌘Q", onQuit)
    }
}

@Composable private fun MenuItem(label: String, key: String, action: (() -> Unit)?) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Row(Modifier.fillMaxWidth().height(32.dp).clickable(enabled = action != null) { action?.invoke() }.padding(horizontal = AssisterSpacing.m), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
        Text(label, Modifier.weight(1f), style = type.body, color = if (action == null) colors.textMuted else colors.textPrimary)
        Text(key, style = type.meta, color = colors.textSecondary)
    }
}
