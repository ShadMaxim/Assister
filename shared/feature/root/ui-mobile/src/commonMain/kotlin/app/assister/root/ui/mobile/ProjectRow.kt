package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun ProjectRow(project: ProjectItem, week: String, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val color = when (project.color) {
        ProjectColor.Green -> colors.projects.green
        ProjectColor.Blue -> colors.projects.blue
        ProjectColor.Yellow -> colors.projects.yellow
        ProjectColor.Pink -> colors.projects.pink
        ProjectColor.Violet -> colors.projects.violet
        ProjectColor.Teal -> colors.projects.teal
    }
    val total = project.progressTotal
    val done = project.progressDone
    Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.projectRow).drawBehind { drawLine(colors.borderDefault, Offset(0f, size.height), Offset(size.width, size.height), AssisterSizes.Stroke.hairline.toPx()) }.clickable(onClick = onClick).padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.l)) {
        Box(Modifier.size(AssisterSpacing.m).background(color, AssisterTheme.shapes.tag))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
            Text(project.name, style = AssisterTheme.typography.body, color = colors.textPrimary)
            if (total != null && done != null) {
                val fraction = if (total == 0) 0f else done.toFloat() / total
                Box(Modifier.width(AssisterSizes.Android.projectProgressWidth).height(AssisterSizes.Android.projectProgressHeight).background(colors.borderStrong)) {
                    Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(color))
                }
            }
        }
        if (total != null && done != null) Text("${project.progressDone}/${project.progressTotal} · ${week.substringBefore(" ·")}", style = AssisterTheme.typography.meta, color = colors.textSecondary)
    }
}

@Composable
@Preview(name = "С прогрессом", widthDp = 412)
private fun ProjectRow_ProgressPreview() {
    AssisterMobilePreview { ProjectRow(ProjectItem("android", "Android", true, progressDone = 1, progressTotal = 2), "W49 · 30.11–06.12") {} }
}

@Composable
@Preview(name = "Пустая неделя", widthDp = 412)
private fun ProjectRow_EmptyWeekPreview() {
    AssisterMobilePreview { ProjectRow(ProjectItem("home", "Дом", false, ProjectColor.Blue, progressDone = 0, progressTotal = 0), "W49 · 30.11–06.12") {} }
}

@Composable
@Preview(name = "Без прогресса", widthDp = 412)
private fun ProjectRow_NoProgressPreview() {
    AssisterMobilePreview { ProjectRow(ProjectItem("garden", "Сад", false, ProjectColor.Pink), "W49 · 30.11–06.12") {} }
}
