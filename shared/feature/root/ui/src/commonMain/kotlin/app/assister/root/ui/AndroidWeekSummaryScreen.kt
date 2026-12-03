package app.assister.root.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.WeekSummaryItem
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.preview.previewClosedWeek

@Composable
internal fun AndroidWeekSummaryDialog(summary: WeekSummaryItem, onWeek: () -> Unit, onArchive: (() -> Unit)?, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = { if (!summary.dismissing) onDismiss() }, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        AndroidWeekSummaryScreen(summary, onWeek, onArchive, onDismiss, Modifier.fillMaxSize())
    }
}

@Composable
internal fun AndroidWeekSummaryScreen(summary: WeekSummaryItem, onWeek: () -> Unit, onArchive: (() -> Unit)?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(modifier.background(colors.bgBase).padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            Text("×", Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Закрыть" }.clickable(enabled = !summary.dismissing, role = Role.Button, onClick = onDismiss), style = type.screenTitle, color = colors.textPrimary)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l)) {
            Text("W${summary.weekStart.takeLast(2)} ЗАКРЫТА · ПН ${summary.weekStart}", style = type.meta, color = colors.textMuted)
            Text("Неделя ${summary.dates} закрыта", style = type.screenTitle, color = colors.textPrimary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                SummaryStat(summary.archived.toString(), "в архив", colors.accent, Modifier.weight(1f))
                SummaryStat(summary.carried.toString(), "перенесено", colors.warning, Modifier.weight(1f))
                SummaryStat(summary.raised.toString(), "из плана", colors.textPrimary, Modifier.weight(1f))
            }
            if (summary.projects.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                    Text("ПО ПРОЕКТАМ · ✓ / ↻ / ↑", style = type.label, color = colors.textMuted)
                    summary.projects.forEach { project ->
                        Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.listRow).border(AssisterSizes.Stroke.hairline, colors.borderDefault).padding(vertical = AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                            Text(project.name, Modifier.weight(1f), style = type.body, color = colors.textPrimary, maxLines = 1)
                            Text("${project.archived} / ${project.carried} / ${project.raised}", style = type.meta, color = colors.textSecondary)
                        }
                    }
                }
            }
            if (summary.mostCarried.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.card).padding(AssisterSpacing.m), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                    Text("ДОЛЬШЕ ВСЕГО ТЯНУТСЯ", style = type.label, color = colors.textMuted)
                    summary.mostCarried.forEach { card -> Row(Modifier.fillMaxWidth()) { Text(card.title, Modifier.weight(1f), style = type.body, color = colors.textPrimary, maxLines = 2); Text("↻${card.carryCount}", style = type.meta, color = colors.warning) } }
                }
            }
            if (summary.dismissFailed) Text("Не удалось закрыть сводку. Попробуйте ещё раз.", style = type.caption, color = colors.danger)
        }
        Column(Modifier.fillMaxWidth().padding(top = AssisterSpacing.s), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            Text("К неделе ${summary.weekStart.takeLast(2).toIntOrNull()?.plus(1) ?: ""}", Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).background(if (summary.dismissing) colors.controlOff else colors.accent, AssisterTheme.shapes.control).clickable(enabled = !summary.dismissing, role = Role.Button, onClick = onWeek).wrapContentHeight(Alignment.CenterVertically).padding(horizontal = AssisterSpacing.l), style = type.bodyStrong, color = if (summary.dismissing) colors.textMuted else colors.onAccent)
            onArchive?.let { archive -> Text("Открыть архив W${summary.weekStart.takeLast(2)}", Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.control).clickable(enabled = !summary.dismissing, role = Role.Button, onClick = archive).wrapContentHeight(Alignment.CenterVertically).padding(horizontal = AssisterSpacing.l), style = type.bodyStrong, color = colors.textPrimary) }
        }
    }
}

@Composable
private fun SummaryStat(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Column(modifier.background(AssisterTheme.colors.surfaceRaised, AssisterTheme.shapes.card).border(AssisterSizes.Stroke.hairline, AssisterTheme.colors.borderDefault, AssisterTheme.shapes.card).padding(AssisterSpacing.s)) {
        Text(value, style = AssisterTheme.typography.number, color = color)
        Text(label, style = AssisterTheme.typography.caption, color = AssisterTheme.colors.textSecondary)
    }
}

@Preview(name = "Android summary", widthDp = 412, heightDp = 915)
@Composable private fun AndroidWeekSummaryPreview() { AssisterPreview(padding = 0.dp) { AndroidWeekSummaryScreen(previewClosedWeek, {}, {}, {}, Modifier.fillMaxSize()) } }

@Preview(name = "Android summary empty", widthDp = 412, heightDp = 915)
@Composable private fun AndroidWeekSummaryEmptyPreview() { AssisterPreview(padding = 0.dp) { AndroidWeekSummaryScreen(previewClosedWeek.copy(projects = kotlinx.collections.immutable.persistentListOf(), mostCarried = kotlinx.collections.immutable.persistentListOf()), {}, null, {}, Modifier.fillMaxSize()) } }

@Preview(name = "Android summary dismissing", widthDp = 412, heightDp = 915)
@Composable private fun AndroidWeekSummaryDismissingPreview() { AssisterPreview(padding = 0.dp) { AndroidWeekSummaryScreen(previewClosedWeek.copy(dismissing = true), {}, {}, {}, Modifier.fillMaxSize()) } }

@Preview(name = "Android summary error", widthDp = 412, heightDp = 915)
@Composable private fun AndroidWeekSummaryErrorPreview() { AssisterPreview(padding = 0.dp) { AndroidWeekSummaryScreen(previewClosedWeek.copy(dismissFailed = true), {}, {}, {}, Modifier.fillMaxSize()) } }
