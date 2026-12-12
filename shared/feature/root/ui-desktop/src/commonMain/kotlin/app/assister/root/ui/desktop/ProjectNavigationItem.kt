package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardIntent
import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.preview.previewRootProject

private object ProjectNavigationItemDimens {
    val navItem = AssisterSizes.Desktop.navItem
    val spacingS = AssisterSpacing.s
    val projectDot = AssisterSizes.Desktop.projectDot
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ProjectNavigationItem(project: ProjectItem, onIntent: (BoardIntent) -> Unit) {
    val colors = AssisterTheme.colors
    var menuExpanded by remember(project.id) { mutableStateOf(false) }
    val color = when (project.color) {
        ProjectColor.Green -> colors.projects.green
        ProjectColor.Blue -> colors.projects.blue
        ProjectColor.Yellow -> colors.projects.yellow
        ProjectColor.Pink -> colors.projects.pink
        ProjectColor.Violet -> colors.projects.violet
        ProjectColor.Teal -> colors.projects.teal
    }
    Box {
        Row(
            modifier = Modifier.fillMaxWidth().height(ProjectNavigationItemDimens.navItem)
                .background(if (project.isSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                .semantics { selected = project.isSelected }
                // onPointerEvent есть только в desktop; pointerInput даёт то же правое нажатие на всех платформах.
                .pointerInput(project.id) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) menuExpanded = true
                        }
                    }
                }
                .clickable { onIntent(BoardIntent.SelectProject(project.id)) }
                .padding(start = ProjectNavigationItemDimens.spacingS),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ProjectNavigationItemDimens.spacingS),
            content = {
                Box(Modifier.width(ProjectNavigationItemDimens.projectDot).height(ProjectNavigationItemDimens.projectDot).background(color, AssisterTheme.shapes.tag))
                Text(
                    text = project.name,
                    style = if (project.isSelected) AssisterTheme.typography.bodyStrong else AssisterTheme.typography.body,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier.width(ProjectNavigationItemDimens.navItem).fillMaxHeight()
                        .semantics { contentDescription = "Действия проекта ${project.name}" }
                        .clickable { menuExpanded = true },
                    contentAlignment = Alignment.Center,
                    content = { Text("⋮", color = colors.textMuted, style = AssisterTheme.typography.body) },
                )
            },
        )
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = colors.surfaceRaised) {
            DropdownMenuItem(
                text = { Text(if (project.isPinned) "Открепить" else "Закрепить", color = colors.textPrimary) },
                onClick = { menuExpanded = false; onIntent(BoardIntent.SetProjectPinned(project.id, !project.isPinned)) },
            )
            DropdownMenuItem(
                text = { Text("Архивировать", color = colors.textPrimary) },
                onClick = { menuExpanded = false; onIntent(BoardIntent.ArchiveProject(project.id)) },
            )
            listOf(
                ProjectColor.Green to "Зелёный",
                ProjectColor.Blue to "Синий",
                ProjectColor.Yellow to "Жёлтый",
                ProjectColor.Pink to "Розовый",
                ProjectColor.Violet to "Фиолетовый",
                ProjectColor.Teal to "Бирюзовый",
            ).forEach { (choice, title) ->
                DropdownMenuItem(
                    text = { Text(if (choice == project.color) "✓ $title" else title, color = colors.textPrimary) },
                    onClick = { menuExpanded = false; onIntent(BoardIntent.SetProjectColor(project.id, choice)) },
                )
            }
        }
    }
}

@Composable
@Preview(name = "Закреплённый проект", widthDp = 220)
private fun ProjectNavigationItem_SelectedPreview() {
    AssisterPreview {
        ProjectNavigationItem(previewRootProject, {})
    }
}

@Composable
@Preview(name = "Другой проект", widthDp = 220)
private fun ProjectNavigationItem_UnselectedPreview() {
    AssisterPreview {
        ProjectNavigationItem(previewRootProject.copy(isSelected = false, isPinned = false), {})
    }
}

@Composable
@Preview(name = "Выбранный незакреплённый", widthDp = 220)
private fun ProjectNavigationItem_SelectedUnpinnedPreview() {
    AssisterPreview { ProjectNavigationItem(previewRootProject.copy(isPinned = false), {}) }
}
