package app.assister.week.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.assister.board.api.ProjectColor
import app.assister.core.ui.theme.AssisterTheme

@Composable
internal fun projectColor(color: ProjectColor): Color {
    val projects = AssisterTheme.colors.projects
    return when (color) {
        ProjectColor.Green -> projects.green
        ProjectColor.Blue -> projects.blue
        ProjectColor.Yellow -> projects.yellow
        ProjectColor.Pink -> projects.pink
        ProjectColor.Violet -> projects.violet
        ProjectColor.Teal -> projects.teal
    }
}
