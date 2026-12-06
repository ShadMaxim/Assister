package app.assister.week.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.assister.board.api.ProjectColor
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing

@Composable
fun projectColor(color: ProjectColor): Color {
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

@Composable
@Preview(name = "Цвета проектов")
private fun ProjectColor_Preview() {
    AssisterPreview {
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            ProjectColor.entries.forEach { Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(projectColor(it), CircleShape)) }
        }
    }
}
