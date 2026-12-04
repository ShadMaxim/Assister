package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

@Composable
internal fun ProjectsScreen(state: BoardUiState, archiveCount: Int?, onIntent: (BoardIntent) -> Unit, onOpen: (String) -> Unit, onArchive: () -> Unit, onSettings: () -> Unit) {
    val colors = AssisterTheme.colors
    Column(Modifier.fillMaxSize().background(colors.bgBase)) {
        Row(Modifier.fillMaxWidth().padding(start = AssisterSpacing.xl, top = AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
            Text("Проекты", Modifier.weight(1f), style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
            Box(Modifier.size(AssisterSizes.Android.touchTarget).clickable(role = Role.Button) { onIntent(BoardIntent.OpenProjectDialog) }, contentAlignment = Alignment.Center) {
                Text("+", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            when (state) {
                BoardUiState.Loading -> Text("Загрузка…", Modifier.padding(AssisterSpacing.xl), color = colors.textSecondary)
                BoardUiState.ProjectsError -> Text("Не удалось загрузить проекты. Повторить", Modifier.clickable { onIntent(BoardIntent.RetryProjects) }.padding(AssisterSpacing.xl), color = colors.textSecondary)
                is BoardUiState.Content -> {
                    listOf("ЗАКРЕПЛЁННЫЕ" to state.projects.filter { it.isPinned }, "ПРОЕКТЫ" to state.projects.filterNot { it.isPinned }).forEach { (title, projects) ->
                        if (projects.isNotEmpty()) {
                            ProjectSectionTitle(title)
                            projects.forEach { project -> ProjectRow(project, state.weekLabel) { onOpen(project.id) } }
                        }
                    }
                }
            }
            ProjectSectionTitle("ДРУГОЕ")
            ProjectAction("Архив проектов", onArchive, archiveCount?.toString())
            ProjectAction("Настройки", onSettings)
        }
    }
}

@Composable
private fun ProjectSectionTitle(title: String) {
    Text(title, Modifier.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.columnInset), style = AssisterTheme.typography.label, color = AssisterTheme.colors.textSecondary)
}

@Composable
private fun ProjectAction(title: String, onClick: () -> Unit, suffix: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).clickable(onClick = onClick).padding(AssisterSpacing.xl), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = AssisterTheme.typography.body, color = AssisterTheme.colors.textPrimary)
        suffix?.let { Text(it, style = AssisterTheme.typography.meta, color = AssisterTheme.colors.textSecondary) }
    }
}

@Composable
private fun ProjectRow(project: ProjectItem, week: String, onClick: () -> Unit) {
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
