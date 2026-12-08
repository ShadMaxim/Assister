package app.assister.inbox.ui.mobile

import app.assister.inbox.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import app.assister.board.api.ProjectColor
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.components.DeadlinePickerButton
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.inbox.ui.preview.previewInboxTriage
import kotlinx.collections.immutable.persistentListOf

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InboxTriage(triage: InboxTriageItem, onIntent: (InboxIntent) -> Unit, onDeadlineDone: () -> Unit) {
    val colors = AssisterTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.surfaceRaised).padding(AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.toast)) {
        Column {
            Text(triage.cardTitle, style = AssisterTheme.typography.bodyStrong, color = colors.textPrimary)
            Text(triage.source, style = AssisterTheme.typography.meta, color = colors.textSecondary)
        }
        Text("В ПРОЕКТ", style = AssisterTheme.typography.meta, color = colors.textSecondary)
        if (triage.projects.isEmpty() && !triage.destinationsFailed) Text(if (triage.destinationsLoading) "Загрузка проектов…" else "Нет активных проектов", style = AssisterTheme.typography.caption, color = colors.textSecondary)
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
            triage.projects.forEach { project ->
                val projects = colors.projects
                val dot = when (project.color) { ProjectColor.Green -> projects.green; ProjectColor.Blue -> projects.blue; ProjectColor.Yellow -> projects.yellow; ProjectColor.Pink -> projects.pink; ProjectColor.Violet -> projects.violet; ProjectColor.Teal -> projects.teal }
                InboxChip(project.name, project.isSelected, !triage.saving, { onIntent(InboxIntent.ChooseProject(project.id)) }, dot)
            }
        }
        if (triage.projectSelected) {
            Text("КОЛОНКА", style = AssisterTheme.typography.meta, color = colors.textSecondary)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
                triage.columns.forEach { column -> InboxChip(column.title, column.selected, !triage.saving, { onIntent(InboxIntent.ChooseColumn(column.id)) }) }
            }
        }
        if (triage.destinationsLoading) Text("Загрузка…", style = AssisterTheme.typography.caption, color = colors.textSecondary)
        if (triage.destinationsFailed) AssisterStateMessage("Не удалось загрузить проект или колонки", onRetry = { onIntent(InboxIntent.RetryDestinations) })
        Text("ДЕДЛАЙН", style = AssisterTheme.typography.meta, color = colors.textSecondary)
        AssisterTextField(triage.deadline, { onIntent(InboxIntent.EditDeadline(it)) }, "ДД.ММ.ГГГГ", onDeadlineDone,
            Modifier.fillMaxWidth().semantics { contentDescription = "Дедлайн" }, readOnly = triage.saving)
        DeadlinePickerButton(triage.deadline, { onIntent(InboxIntent.EditDeadline(it)) }, enabled = !triage.saving)
        if (triage.deadlineInvalid) Text("Укажите дату и, при необходимости, время: ДД.ММ.ГГГГ ЧЧ:ММ", style = AssisterTheme.typography.caption, color = colors.danger)
        triage.error?.let { Text(it, style = AssisterTheme.typography.caption, color = colors.danger) }
        if (triage.saving) Text("Сохранение…", style = AssisterTheme.typography.caption, color = colors.textSecondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            InboxTriageAction("Оставить", !triage.saving, false, Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget)) { onIntent(InboxIntent.KeepInInbox) }
            InboxTriageAction("Переместить", triage.canMove, true, Modifier.weight(1.4f).heightIn(min = AssisterSizes.Android.touchTarget)) { onIntent(InboxIntent.MoveToProject) }
        }
    }
}

@Composable
private fun InboxTriagePreview(triage: InboxTriageItem) {
    AssisterMobilePreview { InboxTriage(triage, {}, {}) }
}

@Composable
@Preview(name = "Проект и колонка выбраны", widthDp = 412)
private fun InboxTriage_ContentPreview() = InboxTriagePreview(previewInboxTriage)

@Composable
@Preview(name = "Проект не выбран", widthDp = 412)
private fun InboxTriage_NoProjectPreview() = InboxTriagePreview(previewInboxTriage.copy(projectSelected = false, canMove = false, deadline = ""))

@Composable
@Preview(name = "Загрузка проектов", widthDp = 412)
private fun InboxTriage_LoadingPreview() = InboxTriagePreview(previewInboxTriage.copy(projects = persistentListOf(), projectSelected = false, destinationsLoading = true, canMove = false))

@Composable
@Preview(name = "Нет проектов", widthDp = 412)
private fun InboxTriage_NoProjectsPreview() = InboxTriagePreview(previewInboxTriage.copy(projects = persistentListOf(), projectSelected = false, canMove = false))

@Composable
@Preview(name = "Ошибка загрузки", widthDp = 412)
private fun InboxTriage_DestinationsFailedPreview() = InboxTriagePreview(previewInboxTriage.copy(columns = persistentListOf(), destinationsFailed = true, canMove = false))

@Composable
@Preview(name = "Неверная дата", widthDp = 412)
private fun InboxTriage_InvalidDeadlinePreview() = InboxTriagePreview(previewInboxTriage.copy(deadline = "31.02", deadlineInvalid = true, canMove = false))

@Composable
@Preview(name = "Сохранение", widthDp = 412)
private fun InboxTriage_SavingPreview() = InboxTriagePreview(previewInboxTriage.copy(saving = true, canMove = false))

@Composable
@Preview(name = "Ошибка переноса", widthDp = 412)
private fun InboxTriage_ErrorPreview() = InboxTriagePreview(previewInboxTriage.copy(error = "Не удалось перенести задачу. Попробуйте ещё раз."))
