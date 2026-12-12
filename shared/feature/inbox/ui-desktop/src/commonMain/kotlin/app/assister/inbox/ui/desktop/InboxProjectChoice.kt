package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.ui.preview.previewInboxProject

private object InboxProjectChoiceDimens {
    val inboxChoice = AssisterSizes.Desktop.inboxChoice
    val spacingS = AssisterSpacing.s
    val spacingXxs = AssisterSpacing.xxs
    val spacingM = AssisterSpacing.m
    val checkbox = AssisterSizes.Desktop.checkbox
    val controlStroke = AssisterSizes.Stroke.control
    val projectDot = AssisterSizes.Desktop.projectDot
}

@Composable
internal fun InboxProjectChoice(project: ProjectItem, number: Int?, enabled: Boolean, onClick: () -> Unit) {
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
        modifier = Modifier.fillMaxWidth().heightIn(min = InboxProjectChoiceDimens.inboxChoice)
            .background(if (project.isSelected) colors.surfaceSelected else colors.surfaceSidebar, shape)
            .selectable(selected = project.isSelected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = InboxProjectChoiceDimens.spacingS, vertical = InboxProjectChoiceDimens.spacingXxs),
        horizontalArrangement = Arrangement.spacedBy(InboxProjectChoiceDimens.spacingM),
        verticalAlignment = Alignment.CenterVertically,
        content = {
            Box(
                modifier = Modifier.size(InboxProjectChoiceDimens.checkbox)
                    .border(InboxProjectChoiceDimens.controlStroke, if (project.isSelected) colors.accent else colors.controlBorder, CircleShape),
                contentAlignment = Alignment.Center,
                content = {
                    if (project.isSelected) {
                        Box(Modifier.size(InboxProjectChoiceDimens.projectDot).background(colors.accent, CircleShape))
                    }
                },
            )
            Box(Modifier.size(InboxProjectChoiceDimens.projectDot).background(projectColor, shape))
            Text(project.name, Modifier.weight(1f), style = typography.body, color = colors.textPrimary)
            number?.let { Text(it.toString(), style = typography.meta, color = colors.textMuted) }
        },
    )
}

@Composable
@Preview(name = "Выбранный проект", widthDp = 230)
private fun InboxProjectChoice_SelectedPreview() {
    AssisterPreview {
        InboxProjectChoice(previewInboxProject, 1, enabled = true, onClick = {})
    }
}

@Composable
@Preview(name = "Другой проект", widthDp = 230)
private fun InboxProjectChoice_UnselectedPreview() {
    AssisterPreview {
        InboxProjectChoice(previewInboxProject.copy(isSelected = false), 2, enabled = true, onClick = {})
    }
}

@Composable
@Preview(name = "Без номера, недоступен", widthDp = 230)
private fun InboxProjectChoice_DisabledPreview() {
    AssisterPreview { InboxProjectChoice(previewInboxProject.copy(isSelected = false), null, enabled = false, onClick = {}) }
}
