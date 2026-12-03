package app.assister.root.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.ui.AndroidBoardContent
import app.assister.board.ui.ArchiveContent
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.ui.AndroidInboxContent
import app.assister.quickadd.ui.AndroidQuickAddDialog
import app.assister.root.api.RootComponent
import app.assister.root.api.VoiceStage
import app.assister.week.ui.AndroidMyWeekContent
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.subscribeAsState

/** Телефонная навигация; адаптация содержимого разделов выполняется в следующих задачах. */
@Composable
fun AndroidRootContent(component: RootComponent, modifier: Modifier = Modifier) {
    val stack by component.stack.subscribeAsState()
    val voice by component.voice.subscribeAsState()
    val search by component.search.subscribeAsState()
    val searchState = search.child?.instance?.uiState?.collectAsState()?.value
    val boardStates = rememberSaveableStateHolder()
    val quickAdd by component.quickAdd.subscribeAsState()
    val inbox by component.inbox.uiState.collectAsState()
    val archiveState = component.archive?.uiState?.collectAsState()?.value
    val voiceState = voice.child?.instance?.uiState?.collectAsState()?.value
    val recording = voiceState?.stage == VoiceStage.Listening
    val active = stack.active.instance
    val board = (stack.items.first { it.instance is RootComponent.Child.Board }.instance as RootComponent.Child.Board).component
    val boardState by board.uiState.collectAsState()
    LaunchedEffect(board) { board.onIntent(BoardIntent.ObserveProjectProgress) }
    LaunchedEffect(active) { if (active is RootComponent.Child.AndroidBoard) board.onIntent(BoardIntent.SelectProject(active.projectId)) }
    val projectId = (boardState as? BoardUiState.Content)?.projects?.firstOrNull { it.isSelected }?.id
    Column(modifier.background(AssisterTheme.colors.bgBase)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
                if (search.child == null) Children(stack, Modifier.fillMaxSize()) { child ->
                    when (val instance = child.instance) {
                        RootComponent.Child.Projects -> AndroidProjectsScreen(boardState, archiveState?.projects?.size, board::onIntent, component::showAndroidProject, component::showArchive, component::showSettings)
                        is RootComponent.Child.AndroidBoard -> boardStates.SaveableStateProvider(instance.projectId) {
                            AndroidBoardContent(board, component::showProjects, component::showSearch, { component.showQuickAdd(instance.projectId) }, { draft, onText -> component.showCommentVoice(draft, onText) }, Modifier.fillMaxSize())
                        }
                        is RootComponent.Child.MyWeek -> AndroidMyWeekContent(instance.component, component::openAndroidWeekCard, Modifier.fillMaxSize())
                        is RootComponent.Child.Inbox -> AndroidInboxContent(instance.component, component::showInboxArchive, Modifier.fillMaxSize())
                        is RootComponent.Child.Archive -> ArchiveContent(instance.component, component::showProjects, Modifier.fillMaxSize(), instance.selectedProjectId)
                        is RootComponent.Child.WeekArchive -> AndroidWeekArchiveContent(instance.component, component::showProjects, Modifier.fillMaxSize())
                        is RootComponent.Child.Settings -> AndroidSettingsContent(instance.component, Modifier.fillMaxSize())
                        is RootComponent.Child.Board -> {
                            val id = projectId
                            if (id == null) AndroidProjectsScreen(boardState, archiveState?.projects?.size, board::onIntent, component::showAndroidProject, component::showArchive, component::showSettings)
                            else boardStates.SaveableStateProvider(id) {
                                AndroidBoardContent(board, component::showProjects, component::showSearch, { component.showQuickAdd(id) }, { draft, onText -> component.showCommentVoice(draft, onText) }, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            search.child?.instance?.let { searchComponent ->
                AndroidSearchContent(searchComponent, component::dismissSearch, { text ->
                    component.dismissSearch()
                    component.showQuickAdd(projectId)
                    component.quickAdd.value.child?.instance?.onIntent(app.assister.quickadd.api.QuickAddIntent.EditText(text))
                }, Modifier.fillMaxSize())
            }
        }
        if (search.child != null || (boardState as? BoardUiState.Content)?.selectedCard == null || (active !is RootComponent.Child.AndroidBoard && active !is RootComponent.Child.Board)) DroidNav(
            selected = if (search.child != null) null else when (active) {
                is RootComponent.Child.MyWeek -> DroidTab.Week
                is RootComponent.Child.Board, RootComponent.Child.Projects, is RootComponent.Child.AndroidBoard -> DroidTab.Projects
                is RootComponent.Child.Inbox -> DroidTab.Inbox
                is RootComponent.Child.Archive, is RootComponent.Child.WeekArchive -> DroidTab.Archive
                else -> null
            },
            count = inbox.openCount ?: 0,
            recording = recording,
            onTab = { tab ->
                if (searchState?.saving != true) {
                    if (search.child != null) component.dismissSearch()
                    when (tab) {
                        DroidTab.Week -> component.showMyWeek()
                        DroidTab.Projects -> component.showProjects()
                        DroidTab.Inbox -> component.showInbox()
                        DroidTab.Archive -> if (active !is RootComponent.Child.Archive) component.showArchive()
                    }
                }
            },
            onVoice = {
                if (searchState?.saving != true) {
                    if (search.child != null) component.dismissSearch()
                    component.showVoice(projectId)
                }
            },
        )
    }
    if ((active is RootComponent.Child.Projects || active is RootComponent.Child.Board && projectId == null) && boardState is BoardUiState.Content && (boardState as BoardUiState.Content).projectDialogOpen) {
        NewProjectDialog(boardState as BoardUiState.Content, board::onIntent)
    }
    voice.child?.instance?.let { AndroidVoiceSheet(it) }
    quickAdd.child?.instance?.let { quick ->
        AndroidQuickAddDialog(quick)
    }
    (boardState as? BoardUiState.Content)?.weekSummary?.let { summary ->
        AndroidWeekSummaryDialog(
            summary = summary,
            onWeek = {
                board.onIntent(BoardIntent.DismissWeekSummary(summary.weekStart))
                component.showMyWeek()
            },
            onArchive = summary.projects.firstOrNull { it.projectId.isNotEmpty() }?.let { project -> {
                board.onIntent(BoardIntent.DismissWeekSummary(summary.weekStart))
                component.showWeekArchive(project.projectId, project.name, summary.weekStart)
            } },
            onDismiss = {
                board.onIntent(BoardIntent.DismissWeekSummary(summary.weekStart))
                component.showBoard()
            },
        )
    }
}

internal enum class DroidTab { Week, Projects, Inbox, Archive }

@Composable
internal fun DroidNav(selected: DroidTab?, count: Int, recording: Boolean, onTab: (DroidTab) -> Unit, onVoice: () -> Unit) {
    val colors = AssisterTheme.colors
    Row(
        Modifier.fillMaxWidth().height(AssisterSizes.Android.bottomNav)
            .background(colors.surfaceSidebar)
            .drawBehind { drawLine(colors.borderDefault, Offset.Zero, Offset(size.width, 0f), AssisterSizes.Stroke.hairline.toPx()) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavItem(0, "Моя неделя", selected == DroidTab.Week, Modifier.weight(1f), { onTab(DroidTab.Week) })
        NavItem(1, "Проекты", selected == DroidTab.Projects, Modifier.weight(1f), { onTab(DroidTab.Projects) })
        Box(
            Modifier.padding(horizontal = AssisterSpacing.columnInset).size(AssisterSizes.Android.micButton)
                .drawBehind { if (recording) drawCircle(colors.accent.copy(alpha = 0.18f), radius = size.minDimension / 2 + AssisterSpacing.columnInset.toPx()) }
                .background(colors.accent, CircleShape)
                .clickable(role = Role.Button, onClick = onVoice)
                .semantics {
                    contentDescription = if (recording) "Голосовая команда, идёт запись" else "Голосовая команда"
                    toggleableState = ToggleableState(recording)
                },
            contentAlignment = Alignment.Center,
        ) { NavIcon(4, colors.onAccent) }
        NavItem(2, "Входящие", selected == DroidTab.Inbox, Modifier.weight(1f), { onTab(DroidTab.Inbox) }, count)
        NavItem(3, "Архив", selected == DroidTab.Archive, Modifier.weight(1f), { onTab(DroidTab.Archive) })
    }
}

@Composable
private fun NavItem(icon: Int, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit, count: Int = 0) {
    Column(
        modifier.height(AssisterSizes.Android.micButton)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val color = if (selected) AssisterTheme.colors.textPrimary else AssisterTheme.colors.textSecondary
        Box {
            NavIcon(icon, color)
            if (count > 0) {
                Text(
                    count.toString(),
                    Modifier.align(Alignment.TopEnd).offset(x = AssisterSpacing.m, y = -AssisterSpacing.xs)
                        .background(AssisterTheme.colors.danger, CircleShape)
                        .padding(horizontal = AssisterSpacing.xs),
                    color = AssisterTheme.colors.bgBase,
                    style = AssisterTheme.typography.meta,
                )
            }
        }
        Spacer(Modifier.height(AssisterSpacing.xs))
        Text(label, color = color, style = AssisterTheme.typography.caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1)
    }
}

@Composable
private fun NavIcon(icon: Int, color: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.size(AssisterSizes.Desktop.quickAddBadge)) {
        val u = size.width / 24f
        val stroke = 2f * u
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, Offset(x1*u,y1*u), Offset(x2*u,y2*u), stroke, StrokeCap.Round)
        fun rect(x: Float, y: Float, w: Float, h: Float) = drawRect(color, Offset(x*u,y*u), Size(w*u,h*u), style = Stroke(stroke))
        when (icon) {
            0 -> { rect(3f,5f,18f,16f); line(3f,10f,21f,10f); line(8f,3f,8f,7f); line(16f,3f,16f,7f) }
            1 -> { rect(3f,3f,7f,7f); rect(14f,3f,7f,7f); rect(3f,14f,7f,7f); rect(14f,14f,7f,7f) }
            2 -> { line(3f,13f,6f,5f); line(6f,5f,18f,5f); line(18f,5f,21f,13f); line(3f,13f,3f,20f); line(3f,20f,21f,20f); line(21f,20f,21f,13f); line(3f,13f,8f,13f); line(8f,13f,9f,15f); line(9f,15f,15f,15f); line(15f,15f,16f,13f); line(16f,13f,21f,13f) }
            3 -> { rect(3f,4f,18f,4f); line(5f,8f,5f,20f); line(5f,20f,19f,20f); line(19f,20f,19f,8f); line(10f,12f,14f,12f) }
            else -> { drawRoundRect(color, Offset(9f*u,3f*u), Size(6f*u,11f*u), androidx.compose.ui.geometry.CornerRadius(3f*u), style = Stroke(stroke)); drawArc(color, 0f, 180f, false, Offset(5f*u,4f*u), Size(14f*u,14f*u), style = Stroke(stroke)); line(12f,18f,12f,21f) }
        }
    }
}
