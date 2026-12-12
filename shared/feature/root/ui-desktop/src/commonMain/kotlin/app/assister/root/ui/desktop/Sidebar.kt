package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.preview.previewRootBoard

private object SidebarDimens {
    val sidebar = AssisterSizes.Desktop.sidebar
    val spacingM = AssisterSpacing.m
    val spacingL = AssisterSpacing.l
    val spacingXl = AssisterSpacing.xl
    val spacingS = AssisterSpacing.s
    val navItem = AssisterSizes.Desktop.navItem
    val hairlineStroke = AssisterSizes.Stroke.hairline
}

@Composable
internal fun Sidebar(
    state: BoardUiState,
    onIntent: (BoardIntent) -> Unit,
    archiveSelected: Boolean,
    onShowArchive: () -> Unit,
    myWeekSelected: Boolean,
    onShowMyWeek: () -> Unit,
    inboxSelected: Boolean,
    inboxOpenCount: Int?,
    onShowInbox: () -> Unit,
    settingsSelected: Boolean = false,
    onShowSettings: () -> Unit = {},
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Box(Modifier.width(SidebarDimens.sidebar).fillMaxHeight().background(colors.surfaceSidebar)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = SidebarDimens.spacingM, vertical = SidebarDimens.spacingL),
            verticalArrangement = Arrangement.spacedBy(SidebarDimens.spacingXl),
            content = {
                Text("Ritm", style = typography.bodyStrong, modifier = Modifier.padding(horizontal = SidebarDimens.spacingS))
                Column {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(SidebarDimens.navItem)
                            .background(if (myWeekSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                            .semantics { selected = myWeekSelected }.clickable(onClick = onShowMyWeek)
                            .padding(horizontal = SidebarDimens.spacingS),
                        contentAlignment = Alignment.CenterStart,
                        content = { Text("Моя неделя", style = if (myWeekSelected) typography.bodyStrong else typography.body, color = colors.textPrimary) },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().height(SidebarDimens.navItem)
                            .background(if (inboxSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                            .semantics { selected = inboxSelected }.clickable(onClick = onShowInbox)
                            .padding(horizontal = SidebarDimens.spacingS),
                        verticalAlignment = Alignment.CenterVertically,
                        content = {
                            Text(
                                text = "Входящие",
                                modifier = Modifier.weight(1f),
                                style = if (inboxSelected) typography.bodyStrong else typography.body,
                                color = colors.textPrimary,
                            )
                            inboxOpenCount?.let { count ->
                                Text(count.toString(), style = typography.label, color = colors.textMuted)
                            }
                        },
                    )
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    if (state == BoardUiState.Loading) AssisterStateMessage("Загрузка проектов…")
                    if (state == BoardUiState.ProjectsError || (state is BoardUiState.Content && state.projectsError)) {
                        AssisterStateMessage("Не удалось загрузить проекты", onRetry = { onIntent(BoardIntent.RetryProjects) })
                    }
                    if (state is BoardUiState.Content) {
                        val projectsActive = !archiveSelected && !myWeekSelected && !inboxSelected && !settingsSelected
                        val pinned = state.projects.filter { it.isPinned }
                        val other = state.projects.filterNot { it.isPinned }
                        if (pinned.isNotEmpty()) {
                            ProjectGroupLabel("ЗАКРЕПЛЁННЫЕ")
                            pinned.forEach { project -> ProjectNavigationItem(project.copy(isSelected = project.isSelected && projectsActive), onIntent) }
                        }
                        ProjectGroupLabel("ПРОЕКТЫ")
                        if (state.projects.isEmpty()) Text("Проектов пока нет", style = typography.caption, color = colors.textMuted, modifier = Modifier.padding(horizontal = SidebarDimens.spacingS))
                        other.forEach { project -> ProjectNavigationItem(project.copy(isSelected = project.isSelected && projectsActive), onIntent) }
                        Box(
                            modifier = Modifier.fillMaxWidth().height(SidebarDimens.navItem)
                                .clickable { onIntent(BoardIntent.OpenProjectDialog) }
                                .padding(horizontal = SidebarDimens.spacingS),
                            contentAlignment = Alignment.CenterStart,
                            content = { Text("+ Новый проект", style = typography.body, color = colors.textMuted) },
                        )
                    }
                }
                Column {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(SidebarDimens.navItem)
                            .background(if (archiveSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                            .semantics { selected = archiveSelected }.clickable(onClick = onShowArchive)
                            .padding(horizontal = SidebarDimens.spacingS),
                        contentAlignment = Alignment.CenterStart,
                        content = { Text("Архив проектов", style = if (archiveSelected) typography.bodyStrong else typography.body, color = colors.textPrimary) },
                    )
                    Box(Modifier.fillMaxWidth().height(SidebarDimens.navItem).background(if (settingsSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item).semantics { selected = settingsSelected }.clickable(onClick = onShowSettings).padding(horizontal = SidebarDimens.spacingS), contentAlignment = Alignment.CenterStart) { Text("Настройки", style = if (settingsSelected) typography.bodyStrong else typography.body, color = colors.textPrimary) }
                }
            },
        )
        Box(
            Modifier.align(Alignment.CenterEnd).width(SidebarDimens.hairlineStroke)
                .fillMaxHeight().background(colors.borderDefault),
        )
    }
}

@Composable
@Preview(name = "Проекты и счётчик", widthDp = 220, heightDp = 520)
private fun Sidebar_ProjectsPreview() {
    AssisterPreview(padding = 0.dp) {
        Sidebar(
            previewRootBoard, {}, false, {}, false, {}, false, 2, {},
        )
    }
}

@Composable
@Preview(name = "Загрузка проектов", widthDp = 220, heightDp = 520)
private fun Sidebar_LoadingPreview() {
    AssisterPreview(padding = 0.dp) {
        Sidebar(
            BoardUiState.Loading, {}, false, {}, false, {}, true, null, {},
        )
    }
}

@Composable
@Preview(name = "Моя неделя выбрана", widthDp = 220, heightDp = 520)
private fun Sidebar_MyWeekPreview() {
    AssisterPreview(padding = 0.dp) { Sidebar(previewRootBoard, {}, false, {}, true, {}, false, 2, {}) }
}

@Composable
@Preview(name = "Архив выбран", widthDp = 220, heightDp = 520)
private fun Sidebar_ArchivePreview() {
    AssisterPreview(padding = 0.dp) { Sidebar(previewRootBoard, {}, true, {}, false, {}, false, 0, {}) }
}

@Composable
@Preview(name = "Настройки выбраны", widthDp = 220, heightDp = 520)
private fun Sidebar_SettingsPreview() {
    AssisterPreview(padding = 0.dp) { Sidebar(previewRootBoard, {}, false, {}, false, {}, false, 2, {}, settingsSelected = true) }
}

@Composable
@Preview(name = "Ошибка проектов", widthDp = 220, heightDp = 520)
private fun Sidebar_ErrorPreview() {
    AssisterPreview(padding = 0.dp) { Sidebar(BoardUiState.ProjectsError, {}, false, {}, false, {}, false, null, {}) }
}
