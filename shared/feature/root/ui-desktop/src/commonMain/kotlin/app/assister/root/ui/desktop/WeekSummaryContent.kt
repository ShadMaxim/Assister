package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.WeekSummaryItem
import app.assister.board.api.WeekSummaryStatus
import app.assister.sync.api.SyncTone
import app.assister.sync.api.SyncUiState
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.preview.previewClosedWeek
import app.assister.root.ui.preview.previewClosedWeekCarried
import kotlinx.collections.immutable.persistentListOf

private object WeekSummaryContentDimens {
    val projectDialogWidth = AssisterSizes.Desktop.projectDialogWidth
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val toastMaxWidth = AssisterSizes.Desktop.toastMaxWidth
    val spacingXxl = AssisterSpacing.xxl
    val spacingXl = AssisterSpacing.xl
    val spacingL = AssisterSpacing.l
    val spacingS = AssisterSpacing.s
    val spacingM = AssisterSpacing.m
    val projectDot = AssisterSizes.Desktop.projectDot
    val spacingToast = AssisterSpacing.toast
    val spacingXs = AssisterSpacing.xs
}

@Composable
private fun PendingClosing(sync: SyncUiState?, dismissing: Boolean, onSync: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(WeekSummaryContentDimens.spacingS)) {
        Text("Ожидает подтверждения сервера", style = typography.meta, color = colors.warning)
        Text(
            text = "Неделя закрыта на устройстве. После синхронизации итоги могут измениться.",
            style = typography.caption,
            color = colors.textSecondary,
        )
        if (sync != null) {
            when {
                sync.busy -> Text("Синхронизация…", style = typography.body, color = colors.textSecondary)
                sync.tone == SyncTone.Error || sync.sendLabel == null ->
                    Text(sync.detail.ifBlank { sync.label }, style = typography.caption, color = colors.danger)
            }
            if (!sync.busy && sync.sendLabel != null) {
                Text(
                    text = requireNotNull(sync.sendLabel),
                    modifier = Modifier.clickable(enabled = !dismissing, role = Role.Button, onClick = onSync)
                        .padding(WeekSummaryContentDimens.spacingS),
                    style = typography.bodyStrong,
                    color = colors.accentText,
                )
            }
        }
    }
}

@Composable
internal fun WeekSummaryContent(
    summary: WeekSummaryItem,
    onOpenArchive: (() -> Unit)? = null,
    syncState: SyncUiState? = null,
    onSync: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shapes = AssisterTheme.shapes
    Column(
        modifier = Modifier.width(WeekSummaryContentDimens.projectDialogWidth)
            .background(colors.surfaceRaised, shapes.dialog)
            .border(WeekSummaryContentDimens.hairlineStroke, colors.borderStrong, shapes.dialog)
            .heightIn(max = WeekSummaryContentDimens.toastMaxWidth)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WeekSummaryContentDimens.spacingXxl, vertical = WeekSummaryContentDimens.spacingXl),
        verticalArrangement = Arrangement.spacedBy(WeekSummaryContentDimens.spacingL),
        content = {
            Text("Неделя ${summary.dates} закрыта", style = typography.screenTitle, color = colors.textPrimary)
            when (summary.status) {
                WeekSummaryStatus.Local -> Unit
                WeekSummaryStatus.Confirmed ->
                    Text("Подтверждено сервером", style = typography.meta, color = colors.accentText)
                WeekSummaryStatus.Pending -> PendingClosing(syncState, summary.dismissing, onSync)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(WeekSummaryContentDimens.spacingS),
                content = {
                    val stats = listOf(
                        Triple("Закрыто в архив", summary.archived, colors.accentText),
                        Triple("Перенесено", summary.carried, colors.warning),
                        Triple("Поднято из плана", summary.raised, colors.textPrimary),
                    )
                    for ((label, count, color) in stats) {
                        Column(
                            modifier = Modifier.weight(1f).background(colors.bgBase, shapes.control)
                                .border(WeekSummaryContentDimens.hairlineStroke, colors.borderDefault, shapes.control)
                                .padding(WeekSummaryContentDimens.spacingM),
                            content = {
                                Text(count.toString(), style = typography.screenTitle, color = color)
                                Text(label, style = typography.caption, color = colors.textMuted)
                            },
                        )
                    }
                },
            )
            if (summary.projects.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(WeekSummaryContentDimens.spacingS)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text("ПРОЕКТ", Modifier.weight(1f), style = typography.label, color = colors.textMuted)
                        Text("АРХИВ · ПЕРЕНОС · ИЗ ПЛАНА", style = typography.label, color = colors.textMuted)
                    }
                    summary.projects.forEach { project ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WeekSummaryContentDimens.spacingS)) {
                            Box(Modifier.size(WeekSummaryContentDimens.projectDot)
                                .background(colors.projects.all[project.color.ordinal], shapes.tag))
                            Text(project.name, Modifier.weight(1f), style = typography.body, color = colors.textPrimary, maxLines = 1)
                            Text("${project.archived} · ${project.carried} · ${project.raised}", style = typography.meta, color = colors.textSecondary)
                        }
                    }
                }
            }
            if (summary.mostCarried.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().border(WeekSummaryContentDimens.hairlineStroke, colors.borderDefault, shapes.control)
                        .padding(WeekSummaryContentDimens.spacingToast),
                    verticalArrangement = Arrangement.spacedBy(WeekSummaryContentDimens.spacingXs),
                    content = {
                        Text("ДОЛЬШЕ ВСЕГО ТЯНУТСЯ", style = typography.label, color = colors.textMuted)
                        summary.mostCarried.forEach { card ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(card.title, Modifier.weight(1f), style = typography.body, color = colors.textPrimary, maxLines = 1)
                                Text("↻${card.carryCount} · ${card.projectName}", style = typography.meta, color = colors.warning)
                            }
                        }
                    },
                )
            }
            if (summary.dismissFailed) {
                Text("Не удалось закрыть сводку. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
            }
            if (onOpenArchive != null) {
                Text(
                    text = "Открыть архив",
                    modifier = Modifier.clickable(enabled = !summary.dismissing, role = Role.Button, onClick = onOpenArchive)
                        .padding(WeekSummaryContentDimens.spacingS),
                    style = typography.bodyStrong,
                    color = colors.textPrimary,
                )
            }
            Text(
                text = "К неделе",
                modifier = Modifier.align(Alignment.End)
                    .background(if (summary.dismissing) colors.controlOff else colors.accent, shapes.control)
                    .clickable(enabled = !summary.dismissing, role = Role.Button, onClick = onDismiss)
                    .padding(horizontal = WeekSummaryContentDimens.spacingL, vertical = WeekSummaryContentDimens.spacingS),
                style = typography.bodyStrong,
                color = if (summary.dismissing) colors.textMuted else colors.onAccent,
            )
        },
    )
}

@Composable
@Preview(name = "Итоги закрытия недели", widthDp = 580, heightDp = 450)
private fun WeekSummaryContent_ClosedPreview() {
    AssisterPreview {
        WeekSummaryContent(previewClosedWeek, onOpenArchive = {}, onDismiss = {})
    }
}

@Composable
@Preview(name = "Ошибка закрытия", widthDp = 580, heightDp = 450)
private fun WeekSummaryContent_FailurePreview() {
    AssisterPreview {
        WeekSummaryContent(previewClosedWeek.copy(dismissFailed = true), onOpenArchive = {}, onDismiss = {})
    }
}

@Composable
@Preview(name = "Закрытие выполняется", widthDp = 580, heightDp = 450)
private fun WeekSummaryContent_DismissingPreview() {
    AssisterPreview { WeekSummaryContent(previewClosedWeek.copy(dismissing = true), onOpenArchive = {}, onDismiss = {}) }
}

@Composable
@Preview(name = "Часто переносимые", widthDp = 580, heightDp = 520)
private fun WeekSummaryContent_CarriedPreview() {
    AssisterPreview { WeekSummaryContent(previewClosedWeekCarried, onOpenArchive = {}, onDismiss = {}) }
}

@Composable
@Preview(name = "Пустая неделя без архива", widthDp = 580, heightDp = 450)
private fun WeekSummaryContent_EmptyPreview() {
    AssisterPreview { WeekSummaryContent(previewClosedWeek.copy(archived = 0, carried = 0, raised = 0, projects = persistentListOf()), onOpenArchive = null, onDismiss = {}) }
}
