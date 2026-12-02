package app.assister.root.ui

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

private object DesktopSidebarDimens {
    val sidebar = AssisterSizes.Desktop.sidebar
    val spacingM = AssisterSpacing.m
    val spacingL = AssisterSpacing.l
    val spacingXl = AssisterSpacing.xl
    val spacingS = AssisterSpacing.s
    val navItem = AssisterSizes.Desktop.navItem
    val hairlineStroke = AssisterSizes.Stroke.hairline
}

@Composable
internal fun DesktopSidebar(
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
    Box(Modifier.width(DesktopSidebarDimens.sidebar).fillMaxHeight().background(colors.surfaceSidebar)) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = DesktopSidebarDimens.spacingM, vertical = DesktopSidebarDimens.spacingL),
            verticalArrangement = Arrangement.spacedBy(DesktopSidebarDimens.spacingXl),
        ) {
            Text("Assister", style = typography.bodyStrong, modifier = Modifier.padding(horizontal = DesktopSidebarDimens.spacingS))
            Column {
                Box(
                    Modifier.fillMaxWidth().height(DesktopSidebarDimens.navItem)
                        .background(if (myWeekSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                        .semantics { selected = myWeekSelected }.clickable(onClick = onShowMyWeek)
                        .padding(horizontal = DesktopSidebarDimens.spacingS), contentAlignment = Alignment.CenterStart,
                ) { Text("Моя неделя", style = if (myWeekSelected) typography.bodyStrong else typography.body, color = colors.textPrimary) }
                Row(
                    Modifier.fillMaxWidth().height(DesktopSidebarDimens.navItem)
                        .background(if (inboxSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                        .semantics { selected = inboxSelected }.clickable(onClick = onShowInbox)
                        .padding(horizontal = DesktopSidebarDimens.spacingS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Входящие",
                        Modifier.weight(1f),
                        style = if (inboxSelected) typography.bodyStrong else typography.body,
                        color = colors.textPrimary,
                    )
                    inboxOpenCount?.let { count ->
                        Text(count.toString(), style = typography.label, color = colors.textMuted)
                    }
                }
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
                    if (state.projects.isEmpty()) Text("Проектов пока нет", style = typography.caption, color = colors.textMuted, modifier = Modifier.padding(horizontal = DesktopSidebarDimens.spacingS))
                    other.forEach { project -> ProjectNavigationItem(project.copy(isSelected = project.isSelected && projectsActive), onIntent) }
                    Box(
                        Modifier.fillMaxWidth().height(DesktopSidebarDimens.navItem)
                            .clickable { onIntent(BoardIntent.OpenProjectDialog) }
                            .padding(horizontal = DesktopSidebarDimens.spacingS),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text("+ Новый проект", style = typography.body, color = colors.textMuted) }
                }
            }
            Column {
                Box(
                    Modifier.fillMaxWidth().height(DesktopSidebarDimens.navItem)
                        .background(if (archiveSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                        .semantics { selected = archiveSelected }.clickable(onClick = onShowArchive)
                        .padding(horizontal = DesktopSidebarDimens.spacingS), contentAlignment = Alignment.CenterStart,
                ) { Text("Архив проектов", style = if (archiveSelected) typography.bodyStrong else typography.body, color = colors.textPrimary) }
                Box(Modifier.fillMaxWidth().height(DesktopSidebarDimens.navItem).background(if (settingsSelected) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item).semantics { selected = settingsSelected }.clickable(onClick = onShowSettings).padding(horizontal = DesktopSidebarDimens.spacingS), contentAlignment = Alignment.CenterStart) { Text("Настройки", style = if (settingsSelected) typography.bodyStrong else typography.body, color = colors.textPrimary) }
            }
        }
        Box(
            Modifier.align(Alignment.CenterEnd).width(DesktopSidebarDimens.hairlineStroke)
                .fillMaxHeight().background(colors.borderDefault),
        )
    }
}

@Composable
@Preview(name = "Проекты и счётчик", widthDp = 220, heightDp = 520)
private fun DesktopSidebar_ProjectsPreview() {
    AssisterPreview(padding = 0.dp) {
        DesktopSidebar(
            previewRootBoard, {}, false, {}, false, {}, false, 2, {},
        )
    }
}

@Composable
@Preview(name = "Загрузка проектов", widthDp = 220, heightDp = 520)
private fun DesktopSidebar_LoadingPreview() {
    AssisterPreview(padding = 0.dp) {
        DesktopSidebar(
            BoardUiState.Loading, {}, false, {}, false, {}, true, null, {},
        )
    }
}
