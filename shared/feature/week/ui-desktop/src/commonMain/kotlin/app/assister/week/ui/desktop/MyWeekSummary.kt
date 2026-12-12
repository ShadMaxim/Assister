package app.assister.week.ui.desktop

import app.assister.week.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.MyWeekSummaryItem
import app.assister.week.ui.preview.previewWeekSummary
import kotlinx.collections.immutable.persistentListOf

private object MyWeekSummaryDimens {
    val cardPanel = AssisterSizes.Desktop.cardPanel
    val spacingXl = AssisterSpacing.xl
    val spacingL = AssisterSpacing.l
    val spacingS = AssisterSpacing.s
    val spacingM = AssisterSpacing.m
    val spacingXs = AssisterSpacing.xs
    val progressStroke = AssisterSizes.Stroke.progress
}

@Composable
internal fun MyWeekSummary(summary: MyWeekSummaryItem) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(
        modifier = Modifier.width(MyWeekSummaryDimens.cardPanel).fillMaxHeight().background(colors.surfaceSidebar)
            .verticalScroll(rememberScrollState()).padding(MyWeekSummaryDimens.spacingXl),
        verticalArrangement = Arrangement.spacedBy(MyWeekSummaryDimens.spacingL),
        content = {
            Column {
                Text(summary.weekTitle, style = type.meta, color = colors.textMuted)
                Text(summary.dates, style = type.panelTitle, color = colors.textPrimary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(MyWeekSummaryDimens.spacingS)) {
                summary.stats.forEach { stat ->
                    Column(Modifier.weight(1f).background(colors.surfaceRaised, AssisterTheme.shapes.card).padding(MyWeekSummaryDimens.spacingM)) {
                        Text(stat.value, style = type.number, color = colors.textPrimary)
                        Text(stat.label, style = type.caption, color = colors.textMuted)
                    }
                }
            }
            summary.weeklyPlan?.let { plan ->
                Column(
                    modifier = Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card).padding(MyWeekSummaryDimens.spacingM),
                    verticalArrangement = Arrangement.spacedBy(MyWeekSummaryDimens.spacingXs),
                    content = {
                        Text("ПЛАН НЕДЕЛИ", style = type.meta, color = colors.textMuted)
                        Text("${plan.open} из ${plan.target} открытых", style = type.number, color = colors.textPrimary)
                        plan.projects.forEach { project ->
                            Row {
                                Text(project.name, Modifier.weight(1f), style = type.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(project.open.toString(), style = type.meta, color = colors.textMuted)
                            }
                        }
                    },
                )
            }
            if (summary.projects.isNotEmpty()) {
                Text("ПО ПРОЕКТАМ", style = type.meta, color = colors.textMuted)
                summary.projects.forEach { bar ->
                    Column(verticalArrangement = Arrangement.spacedBy(MyWeekSummaryDimens.spacingXs)) {
                        Row {
                            Text(bar.name, Modifier.weight(1f), style = type.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(bar.value, style = type.meta, color = colors.textMuted)
                        }
                        Box(Modifier.fillMaxWidth().height(MyWeekSummaryDimens.progressStroke).background(colors.borderDefault)) {
                            Box(Modifier.fillMaxWidth(bar.progress).height(MyWeekSummaryDimens.progressStroke).background(projectColor(bar.color)))
                        }
                    }
                }
            }
            summary.forecast?.let { forecast ->
                Column(
                    modifier = Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card).padding(MyWeekSummaryDimens.spacingM),
                    verticalArrangement = Arrangement.spacedBy(MyWeekSummaryDimens.spacingXs),
                    content = {
                        Text(forecast.title, style = type.meta, color = colors.textMuted)
                        Text(forecast.lead, style = type.body, color = colors.textSecondary)
                        forecast.lines.forEach { line -> Text(line, style = type.body, color = colors.textPrimary) }
                    },
                )
            }
        },
    )
}

@Composable
@Preview(name = "С прогнозом закрытия", widthDp = 355, heightDp = 450)
private fun MyWeekSummary_ForecastPreview() {
    AssisterPreview {
        MyWeekSummary(previewWeekSummary)
    }
}

@Composable
@Preview(name = "Итоги недели", widthDp = 355, heightDp = 450)
private fun MyWeekSummary_OverviewPreview() {
    AssisterPreview {
        MyWeekSummary(previewWeekSummary.copy(forecast = null))
    }
}

@Composable
@Preview(name = "Без проектов", widthDp = 355, heightDp = 450)
private fun MyWeekSummary_NoProjectsPreview() {
    AssisterPreview { MyWeekSummary(previewWeekSummary.copy(projects = persistentListOf(), forecast = null)) }
}
