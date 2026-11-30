package app.assister.root.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.WeekSummaryItem
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

@Composable
internal fun WeekSummaryDialog(summary: WeekSummaryItem, onOpenArchive: (() -> Unit)? = null, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = { if (!summary.dismissing) onDismiss() },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        WeekSummaryContent(summary, onOpenArchive, onDismiss)
    }
}

@Composable
internal fun WeekSummaryContent(summary: WeekSummaryItem, onOpenArchive: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shapes = AssisterTheme.shapes
    Column(
        Modifier.width(AssisterSizes.Desktop.projectDialogWidth)
            .background(colors.surfaceRaised, shapes.dialog)
            .border(AssisterSizes.Stroke.hairline, colors.borderStrong, shapes.dialog)
            .heightIn(max = AssisterSizes.Desktop.toastMaxWidth)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AssisterSpacing.xxl, vertical = AssisterSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l),
    ) {
        Text("Неделя ${summary.dates} закрыта", style = typography.screenTitle, color = colors.textPrimary)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        ) {
            val stats = listOf(
                Triple("Закрыто в архив", summary.archived, colors.accentText),
                Triple("Перенесено", summary.carried, colors.warning),
                Triple("Поднято из плана", summary.raised, colors.textPrimary),
            )
            for ((label, count, color) in stats) {
                Column(
                    Modifier.weight(1f).background(colors.bgBase, shapes.control)
                        .border(AssisterSizes.Stroke.hairline, colors.borderDefault, shapes.control)
                        .padding(AssisterSpacing.m),
                ) {
                    Text(count.toString(), style = typography.screenTitle, color = color)
                    Text(label, style = typography.caption, color = colors.textMuted)
                }
            }
        }
        if (summary.projects.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                Row(Modifier.fillMaxWidth()) {
                    Text("ПРОЕКТ", Modifier.weight(1f), style = typography.label, color = colors.textMuted)
                    Text("АРХИВ · ПЕРЕНОС · ИЗ ПЛАНА", style = typography.label, color = colors.textMuted)
                }
                summary.projects.forEach { project ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                        Box(Modifier.size(AssisterSizes.Desktop.projectDot)
                            .background(colors.projects.all[project.color.ordinal], shapes.tag))
                        Text(project.name, Modifier.weight(1f), style = typography.body, color = colors.textPrimary, maxLines = 1)
                        Text("${project.archived} · ${project.carried} · ${project.raised}", style = typography.meta, color = colors.textSecondary)
                    }
                }
            }
        }
        if (summary.mostCarried.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().border(AssisterSizes.Stroke.hairline, colors.borderDefault, shapes.control)
                    .padding(AssisterSpacing.toast),
                verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs),
            ) {
                Text("ДОЛЬШЕ ВСЕГО ТЯНУТСЯ", style = typography.label, color = colors.textMuted)
                summary.mostCarried.forEach { card ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(card.title, Modifier.weight(1f), style = typography.body, color = colors.textPrimary, maxLines = 1)
                        Text("↻${card.carryCount} · ${card.projectName}", style = typography.meta, color = colors.warning)
                    }
                }
            }
        }
        if (summary.dismissFailed) {
            Text("Не удалось закрыть сводку. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
        }
        if (onOpenArchive != null) {
            Text(
                "Открыть архив",
                modifier = Modifier.clickable(enabled = !summary.dismissing, role = Role.Button, onClick = onOpenArchive)
                    .padding(AssisterSpacing.s),
                style = typography.bodyStrong,
                color = colors.textPrimary,
            )
        }
        Text(
            "К неделе",
            modifier = Modifier.align(Alignment.End)
                .background(if (summary.dismissing) colors.controlOff else colors.accent, shapes.control)
                .clickable(enabled = !summary.dismissing, role = Role.Button, onClick = onDismiss)
                .padding(horizontal = AssisterSpacing.l, vertical = AssisterSpacing.s),
            style = typography.bodyStrong,
            color = if (summary.dismissing) colors.textMuted else colors.onAccent,
        )
    }
}
