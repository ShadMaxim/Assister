package app.assister.inbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxColumnItem
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxTriageItem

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
        Spacer(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(AssisterSizes.Stroke.hairline).background(colors.borderDefault))
        Column(
            Modifier.fillMaxHeight().padding(AssisterSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xl),
        ) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xl),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                    Text("РАЗОБРАТЬ", style = typography.label, color = colors.textMuted)
                    Text(triage.cardTitle, Modifier.semantics { heading() }, style = typography.screenTitle, color = colors.textPrimary)
                }
                ProjectChoices(triage, onIntent)
                if (triage.projectSelected) ColumnChoices(triage, onIntent)
                if (triage.destinationsFailed) {
                    AssisterStateMessage("Не удалось загрузить проект или колонки", onRetry = { onIntent(InboxIntent.RetryDestinations) })
                }
                TriageDeadline(triage, onIntent, deadlineModifier, onDeadlineDone)
                Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    Text("источник", style = typography.caption, color = colors.textMuted)
                    Text(triage.source, style = typography.meta, color = colors.textPrimary)
                }
            }
            triage.error?.let { Text(it, style = typography.caption, color = colors.danger) }
            if (triage.saving) Text("Сохранение…", style = typography.caption, color = colors.textMuted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                TriageAction("Оставить", !triage.saving, primary = false, modifier = Modifier.weight(1f)) {
                    onIntent(InboxIntent.KeepInInbox)
                }
                TriageAction(
                    text = "Переместить ↵",
                    enabled = triage.canMove,
                    primary = true,
                    modifier = Modifier.weight(1.4f),
                ) {
                    onIntent(InboxIntent.MoveToProject)
                }
            }
        }
    }
}

@Composable
private fun ProjectChoices(triage: InboxTriageItem, onIntent: (InboxIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
        Text("ПРОЕКТ", style = typography.label, color = colors.textMuted)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xxs)) {
            triage.projects.forEachIndexed { index, project ->
                ProjectChoice(project, number = (index + 1).takeIf { it <= 5 }, enabled = !triage.saving) {
                    onIntent(InboxIntent.ChooseProject(project.id))
                }
            }
        }
        if (triage.projects.isEmpty() && !triage.destinationsFailed) {
            Text(
                if (triage.destinationsLoading) "Загрузка проектов…" else "Нет активных проектов",
                style = typography.caption,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun ProjectChoice(project: ProjectItem, number: Int?, enabled: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shape = AssisterTheme.shapes.item
    val swatch = colors.projects
    val projectColor = when (project.color) {
        ProjectColor.Green -> swatch.green
        ProjectColor.Blue -> swatch.blue
        ProjectColor.Yellow -> swatch.yellow
        ProjectColor.Pink -> swatch.pink
        ProjectColor.Violet -> swatch.violet
        ProjectColor.Teal -> swatch.teal
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Desktop.inboxChoice)
            .background(if (project.isSelected) colors.surfaceSelected else colors.surfaceSidebar, shape)
            .selectable(selected = project.isSelected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = AssisterSpacing.s, vertical = AssisterSpacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(AssisterSizes.Desktop.checkbox)
                .border(AssisterSizes.Stroke.control, if (project.isSelected) colors.accent else colors.controlBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (project.isSelected) {
                Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(colors.accent, CircleShape))
            }
        }
        Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(projectColor, shape))
        Text(project.name, Modifier.weight(1f), style = typography.body, color = colors.textPrimary)
        number?.let { Text(it.toString(), style = typography.meta, color = colors.textMuted) }
    }
}

@Composable
private fun ColumnChoices(triage: InboxTriageItem, onIntent: (InboxIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
        Text("КОЛОНКА", style = typography.label, color = colors.textMuted)
        triage.columns.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
                row.forEach { column ->
                    ColumnChoice(column, enabled = !triage.saving, Modifier.weight(1f)) {
                        onIntent(InboxIntent.ChooseColumn(column.id))
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (triage.columns.isEmpty() && !triage.destinationsFailed) {
            Text(
                if (triage.destinationsLoading) "Загрузка колонок…" else "Нет доступных колонок",
                style = typography.caption,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun ColumnChoice(column: InboxColumnItem, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.item
    Box(
        modifier.heightIn(min = AssisterSizes.Desktop.inboxChoice)
            .background(if (column.selected) colors.accent else colors.surfaceSidebar, shape)
            .border(AssisterSizes.Stroke.hairline, if (column.selected) colors.accent else colors.borderStrong, shape)
            .selectable(selected = column.selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = AssisterSpacing.s, vertical = AssisterSpacing.xxs),
        contentAlignment = Alignment.Center,
    ) {
        Text(column.title, style = AssisterTheme.typography.body, color = if (column.selected) colors.onAccent else colors.textPrimary)
    }
}

@Composable
private fun TriageDeadline(
    triage: InboxTriageItem,
    onIntent: (InboxIntent) -> Unit,
    inputModifier: Modifier,
    onDone: () -> Unit,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m), verticalAlignment = Alignment.CenterVertically) {
            Text("дедлайн", style = typography.caption, color = colors.textMuted)
            Text("D — задать", Modifier.clearAndSetSemantics {}, style = typography.meta, color = colors.textMuted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            AssisterTextField(
                value = triage.deadline,
                onValueChange = { onIntent(InboxIntent.EditDeadline(it)) },
                placeholder = "ДД.ММ.ГГГГ",
                onSubmit = onDone,
                modifier = inputModifier.weight(1f).semantics { contentDescription = "Дедлайн" },
                readOnly = triage.saving,
            )
            if (triage.deadline.isNotEmpty()) {
                Text(
                    "Снять",
                    Modifier.clickable(enabled = !triage.saving, role = Role.Button) { onIntent(InboxIntent.EditDeadline("")) }
                        .padding(AssisterSpacing.s),
                    style = typography.caption,
                    color = colors.textMuted,
                )
            }
        }
        if (triage.deadlineInvalid) {
            Text("Укажите дату в формате ДД.ММ.ГГГГ", style = typography.caption, color = colors.danger)
        }
    }
}

@Composable
private fun TriageAction(text: String, enabled: Boolean, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.control
    val background = when {
        primary && enabled -> colors.accent
        primary -> colors.surfaceMuted
        else -> colors.surfaceSidebar
    }
    val foreground = when {
        !enabled -> colors.textMuted
        primary -> colors.onAccent
        else -> colors.textPrimary
    }
    Box(
        modifier.heightIn(min = AssisterSizes.Desktop.inboxAction)
            .background(background, shape)
            .border(AssisterSizes.Stroke.hairline, if (primary && enabled) colors.accent else colors.borderStrong, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = AssisterSpacing.s, vertical = AssisterSpacing.xxs),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AssisterTheme.typography.bodyStrong, color = foreground)
    }
}
