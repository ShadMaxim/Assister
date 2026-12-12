package app.assister.desktop

import androidx.compose.foundation.background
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
import app.assister.board.api.BoardUiState
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.board.api.BoardItem
import app.assister.core.ui.preview.AssisterPreview
import kotlinx.collections.immutable.persistentListOf

@Composable internal fun MenuContent(state: BoardUiState, onQuickAdd: () -> Unit, onVoice: () -> Unit, onOpen: () -> Unit, onSettings: () -> Unit, onQuit: () -> Unit, hotKeyAvailable: Boolean = true) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    val board = state as? BoardUiState.Content
    val cards = board?.board?.columns?.flatMap { it.cards }.orEmpty()
    val open = cards.count { !it.isDone }
    val done = cards.count { it.isDone }
    Column(Modifier.width(AssisterSizes.Desktop.menuBarWidth).height(AssisterSizes.Desktop.menuBarHeight).background(colors.surfaceRaised, AssisterTheme.shapes.popover).padding(AssisterSpacing.columnInset)) {
        Column(Modifier.fillMaxWidth().padding(AssisterSpacing.m), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            Row { Text(APP_NAME, Modifier.weight(1f), style = type.bodyStrong, color = colors.textPrimary); Text("локально", style = type.meta, color = colors.textSecondary) }
            Text("${board?.weekLabel ?: "Текущая неделя"} · $open открыто · $done выполнено", style = type.meta, color = colors.textSecondary)
            Text(board?.timeUntilClose?.takeIf { it.isNotBlank() } ?: "", style = type.meta, color = colors.textMuted)
        }
        HorizontalDivider(color = colors.borderDefault)
        MenuItem("Быстро добавить…", if (hotKeyAvailable) AssisterTheme.shortcuts.quickAdd else "", onQuickAdd)
        MenuItem("Голосовая команда", "⌥Space", onVoice)
        HorizontalDivider(Modifier.padding(top = AssisterSpacing.s), color = colors.borderDefault)
        Text("БЛИЖАЙШИЕ ДЕДЛАЙНЫ", Modifier.padding(AssisterSpacing.m), style = type.meta, color = colors.textSecondary)
        cards.filter { !it.isDone && it.deadline != null }.sortedBy { it.deadline }.take(4).forEach { card ->
            MenuItem(card.title, card.deadline ?: "") {}
        }
        Spacer(Modifier.weight(1f))
        HorizontalDivider(color = colors.borderDefault)
        MenuItem("Открыть $APP_NAME", "⌘O", onOpen)
        MenuItem("Настройки…", "⌘,", onSettings)
        MenuItem("Завершить", "⌘Q", onQuit)
    }
}

private val previewMenuBoard = BoardUiState.Content(
    weekLabel = "30 ноя — 6 дек",
    projects = persistentListOf(),
    board = BoardItem(
        projectName = "Android",
        progressLabel = "1/3",
        columns = persistentListOf(ColumnItem("current", "Текущая неделя", "1/3", .3f, persistentListOf(
            CardItem("release", "Подготовить релиз Compose", false, deadline = "04.12"),
            CardItem("docs", "Обновить документацию", false, deadline = "05.12"),
            CardItem("tests", "Прогнать UI-тесты", true),
        ))),
        projectId = "android",
    ),
    timeUntilClose = "до закрытия 4 д 6 ч",
)

@Composable
@Preview(name = "С дедлайнами")
private fun MenuContent_ContentPreview() {
    AssisterPreview { MenuContent(previewMenuBoard, {}, {}, {}, {}, {}) }
}

@Composable
@Preview(name = "Без дедлайнов")
private fun MenuContent_NoDeadlinesPreview() {
    AssisterPreview { MenuContent(previewMenuBoard.copy(board = null, timeUntilClose = ""), {}, {}, {}, {}, {}) }
}

@Composable
@Preview(name = "Загрузка")
private fun MenuContent_LoadingPreview() {
    AssisterPreview { MenuContent(BoardUiState.Loading, {}, {}, {}, {}, {}) }
}
