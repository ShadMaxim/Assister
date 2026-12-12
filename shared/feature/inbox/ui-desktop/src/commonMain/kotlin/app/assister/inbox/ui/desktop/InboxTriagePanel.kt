package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxTriageItem
import app.assister.inbox.ui.preview.previewInboxTriage
import kotlinx.collections.immutable.persistentListOf

private object InboxTriagePanelDimens {
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingXl = AssisterSpacing.xl
    val spacingXs = AssisterSpacing.xs
    val spacingS = AssisterSpacing.s
}

@Composable
internal fun InboxTriagePanel(
    triage: InboxTriageItem,
    onIntent: (InboxIntent) -> Unit,
    deadlineModifier: Modifier,
    onDeadlineDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Box(modifier.background(colors.surfaceSidebar)) {
        Spacer(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(InboxTriagePanelDimens.hairlineStroke).background(colors.borderDefault))
        Column(
            modifier = Modifier.fillMaxHeight().padding(InboxTriagePanelDimens.spacingXl),
            verticalArrangement = Arrangement.spacedBy(InboxTriagePanelDimens.spacingXl),
            content = {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(InboxTriagePanelDimens.spacingXl),
                    content = {
                        Column(verticalArrangement = Arrangement.spacedBy(InboxTriagePanelDimens.spacingXs)) {
                            Text("РАЗОБРАТЬ", style = typography.label, color = colors.textMuted)
                            Text(triage.cardTitle, Modifier.semantics { heading() }, style = typography.screenTitle, color = colors.textPrimary)
                        }
                        InboxProjectChoices(triage, onIntent)
                        if (triage.projectSelected) InboxColumnChoices(triage, onIntent)
                        if (triage.destinationsFailed) {
                            AssisterStateMessage("Не удалось загрузить проект или колонки", onRetry = { onIntent(InboxIntent.RetryDestinations) })
                        }
                        InboxTriageDeadline(triage, onIntent, deadlineModifier, onDeadlineDone)
                        Row(horizontalArrangement = Arrangement.spacedBy(InboxTriagePanelDimens.spacingS)) {
                            Text("источник", style = typography.caption, color = colors.textMuted)
                            Text(triage.source, style = typography.meta, color = colors.textPrimary)
                        }
                    },
                )
                triage.error?.let { Text(it, style = typography.caption, color = colors.danger) }
                if (triage.saving) Text("Сохранение…", style = typography.caption, color = colors.textMuted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InboxTriagePanelDimens.spacingS)) {
                    InboxTriageAction("Оставить", !triage.saving, primary = false, modifier = Modifier.weight(1f)) {
                        onIntent(InboxIntent.KeepInInbox)
                    }
                    InboxTriageAction(
                        text = "Переместить ↵",
                        enabled = triage.canMove,
                        primary = true,
                        modifier = Modifier.weight(1.4f),
                        onClick = {
                            onIntent(InboxIntent.MoveToProject)
                        },
                    )
                }
            },
        )
    }
}

@Composable
@Preview(name = "Выбор назначения", widthDp = 360, heightDp = 590)
private fun InboxTriagePanel_DestinationPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxTriagePanel(previewInboxTriage, {}, Modifier, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Загрузка вариантов", widthDp = 360, heightDp = 590)
private fun InboxTriagePanel_LoadingPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxTriagePanel(previewInboxTriage.copy(destinationsLoading = true, canMove = false), {}, Modifier, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Ошибка перемещения", widthDp = 360, heightDp = 590)
private fun InboxTriagePanel_ErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxTriagePanel(previewInboxTriage.copy(error = "Не удалось перенести карточку."), {}, Modifier, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Проект не выбран", widthDp = 360, heightDp = 590)
private fun InboxTriagePanel_NoProjectPreview() {
    AssisterPreview(padding = 0.dp) { InboxTriagePanel(previewInboxTriage.copy(projectSelected = false, columns = persistentListOf(), canMove = false), {}, Modifier, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Ошибка загрузки вариантов", widthDp = 360, heightDp = 590)
private fun InboxTriagePanel_DestinationsFailedPreview() {
    AssisterPreview(padding = 0.dp) { InboxTriagePanel(previewInboxTriage.copy(destinationsFailed = true, canMove = false), {}, Modifier, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Неверная дата", widthDp = 360, heightDp = 590)
private fun InboxTriagePanel_InvalidDeadlinePreview() {
    AssisterPreview(padding = 0.dp) { InboxTriagePanel(previewInboxTriage.copy(deadline = "31.02", deadlineInvalid = true, canMove = false), {}, Modifier, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Сохранение", widthDp = 360, heightDp = 590)
private fun InboxTriagePanel_SavingPreview() {
    AssisterPreview(padding = 0.dp) { InboxTriagePanel(previewInboxTriage.copy(saving = true, canMove = false), {}, Modifier, {}, Modifier.fillMaxSize()) }
}
