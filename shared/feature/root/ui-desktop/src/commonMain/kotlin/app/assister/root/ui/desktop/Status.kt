package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardUiState
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object StatusDimens {
    val statusBar = AssisterSizes.Desktop.statusBar
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingL = AssisterSpacing.l
}

/** Локальный профиль не имеет статуса синхронизации. Подсказки описывают доступные действия. */
@Composable
internal fun Status(hints: String, modifier: Modifier = Modifier, syncStatus: (@Composable () -> Unit)? = null) {
    val colors = AssisterTheme.colors
    Box(modifier.height(StatusDimens.statusBar).background(colors.bgSunken)) {
        Box(Modifier.fillMaxWidth().height(StatusDimens.hairlineStroke).background(colors.borderDefault))
        Row(Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = StatusDimens.spacingL), verticalAlignment = Alignment.CenterVertically) {
            if (syncStatus != null) syncStatus() else Text("Локальный режим", style = AssisterTheme.typography.meta, color = colors.textMuted, maxLines = 1)
            Text(
                text = hints,
                modifier = Modifier.weight(1f).padding(start = StatusDimens.spacingL),
                style = AssisterTheme.typography.meta,
                color = colors.textMuted,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun statusHints(state: BoardUiState, archiveSelected: Boolean): String {
    val content = state as? BoardUiState.Content
    val hints = buildList {
        if (archiveSelected) add("Tab — переход между действиями")
        else if (content?.board != null) add("↵ — добавить в поле")
        val projectCount = minOf(content?.projects?.size ?: 0, 5)
        if (projectCount > 0) add(if (projectCount == 1) "⌘1 — проект" else "⌘1…$projectCount — проекты")
    }
    return hints.joinToString(" · ")
}

@Composable
@Preview(name = "Горячие клавиши доски", widthDp = 690)
private fun Status_BoardPreview() {
    AssisterPreview {
        Status("↑↓ — выбор · ↵ — открыть · X — выполнить", Modifier.fillMaxWidth())
    }
}

@Composable
@Preview(name = "Горячие клавиши Входящих", widthDp = 690)
private fun Status_InboxPreview() {
    AssisterPreview {
        Status("↓ — к списку · J/K — выбрать · M — разобрать · X — выполнить", Modifier.fillMaxWidth())
    }
}
