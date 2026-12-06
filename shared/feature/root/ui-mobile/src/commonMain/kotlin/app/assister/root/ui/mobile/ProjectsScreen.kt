package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.root.ui.preview.previewRootBoard
import kotlinx.collections.immutable.persistentListOf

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
private fun ProjectsScreenPreview(state: BoardUiState, archiveCount: Int? = 2) {
    AssisterMobilePreview(Modifier.fillMaxSize()) { ProjectsScreen(state, archiveCount, {}, {}, {}, {}) }
}

@Composable
@Preview(name = "Проекты", widthDp = 412, heightDp = 915)
private fun ProjectsScreen_ContentPreview() = ProjectsScreenPreview(previewRootBoard.copy(projects = persistentListOf(
    ProjectItem("android", "Android", true, isPinned = true, progressDone = 1, progressTotal = 2),
    ProjectItem("home", "Дом", false, ProjectColor.Blue, progressDone = 0, progressTotal = 3),
    ProjectItem("garden", "Сад", false, ProjectColor.Yellow),
)))

@Composable
@Preview(name = "Без закреплённых и архива", widthDp = 412, heightDp = 915)
private fun ProjectsScreen_NoPinnedPreview() = ProjectsScreenPreview(previewRootBoard.copy(projects = persistentListOf(ProjectItem("home", "Дом", false, ProjectColor.Blue))), archiveCount = null)

@Composable
@Preview(name = "Нет проектов", widthDp = 412, heightDp = 915)
private fun ProjectsScreen_EmptyPreview() = ProjectsScreenPreview(previewRootBoard.copy(projects = persistentListOf(), board = null))

@Composable
@Preview(name = "Загрузка", widthDp = 412, heightDp = 915)
private fun ProjectsScreen_LoadingPreview() = ProjectsScreenPreview(BoardUiState.Loading)

@Composable
@Preview(name = "Ошибка", widthDp = 412, heightDp = 915)
private fun ProjectsScreen_ErrorPreview() = ProjectsScreenPreview(BoardUiState.ProjectsError)
