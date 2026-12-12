package app.assister.week.ui.desktop

import app.assister.week.ui.*
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.MyWeekIntent
import app.assister.week.api.MyWeekUiState
import app.assister.week.ui.preview.previewMyWeek

private object MyWeekHeaderDimens {
    val spacingM = AssisterSpacing.m
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingXs = AssisterSpacing.xs
}

@Composable
internal fun MyWeekHeader(state: MyWeekUiState.Content, onIntent: (MyWeekIntent) -> Unit) {
    val colors = AssisterTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MyWeekHeaderDimens.spacingM)) {
        Text("Моя неделя", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
        Text(state.header, Modifier.weight(1f), style = AssisterTheme.typography.meta, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = if (state.hideCompleted) "Показать выполненные" else "Скрыть выполненные",
            modifier = Modifier.border(MyWeekHeaderDimens.hairlineStroke, colors.borderDefault, AssisterTheme.shapes.item)
                .clickable(enabled = !state.filterBusy, role = Role.Button) { onIntent(MyWeekIntent.SetHideCompleted(!state.hideCompleted)) }
                .padding(horizontal = MyWeekHeaderDimens.spacingM, vertical = MyWeekHeaderDimens.spacingXs),
            style = AssisterTheme.typography.caption,
            color = colors.textPrimary,
        )
    }
}

@Composable
@Preview(name = "Выполненные скрыты", widthDp = 770)
private fun MyWeekHeader_FilteredPreview() {
    AssisterPreview {
        MyWeekHeader(previewMyWeek, {})
    }
}

@Composable
@Preview(name = "Все задачи", widthDp = 770)
private fun MyWeekHeader_AllPreview() {
    AssisterPreview {
        MyWeekHeader(previewMyWeek.copy(hideCompleted = false), {})
    }
}

@Composable
@Preview(name = "Фильтр сохраняется", widthDp = 770)
private fun MyWeekHeader_FilterBusyPreview() {
    AssisterPreview { MyWeekHeader(previewMyWeek.copy(filterBusy = true), {}) }
}
