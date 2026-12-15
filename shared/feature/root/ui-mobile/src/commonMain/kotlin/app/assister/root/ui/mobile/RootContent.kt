package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.api.RootComponent
import app.assister.voice.api.VoiceStage
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.subscribeAsState

/** Телефонная навигация; адаптация содержимого разделов выполняется в следующих задачах. */
@Composable
internal fun RootContent(component: RootComponent, ui: MobileRootUi, modifier: Modifier = Modifier) {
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
    val board = component.board
    val boardState by board.uiState.collectAsState()
    val projectId = (boardState as? BoardUiState.Content)?.projects?.firstOrNull { it.isSelected }?.id
    Column(modifier.background(AssisterTheme.colors.bgBase)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
                if (search.child == null) Children(stack, Modifier.fillMaxSize()) { child ->
                    when (val instance = child.instance) {
                        RootComponent.Child.ProjectList -> ProjectsScreen(boardState, archiveState?.projects?.size, board::onIntent, component::showProject, component::showArchive, component::showSettings)
                        is RootComponent.Child.ProjectBoard -> boardStates.SaveableStateProvider(instance.projectId) {
                            ui.board.Content(board, Modifier.fillMaxSize())
                        }
                        is RootComponent.Child.MyWeek -> ui.myWeek.Content(instance.component, Modifier.fillMaxSize())
                        is RootComponent.Child.Inbox -> ui.inbox.Content(instance.component, Modifier.fillMaxSize())
                        is RootComponent.Child.Archive -> ui.archive.Content(instance.component, instance.selectedProjectId, Modifier.fillMaxSize())
                        is RootComponent.Child.WeekArchive -> ui.weekArchive.Content(instance.component, Modifier.fillMaxSize())
                        is RootComponent.Child.Settings -> {
                            val section: @Composable () -> Unit = {
                                component.sync?.let { ui.sync.Content(it, app.assister.sync.api.SyncPlacement.Settings) }
                            }
                            CompositionLocalProvider(app.assister.settings.api.LocalSyncSection provides section) {
                                ui.settings.Content(instance.component, Modifier.fillMaxSize())
                            }
                        }
                        is RootComponent.Child.Board -> {
                            val id = projectId
                            if (id == null) ProjectsScreen(boardState, archiveState?.projects?.size, board::onIntent, component::showProject, component::showArchive, component::showSettings)
                            else boardStates.SaveableStateProvider(id) {
                                ui.board.Content(board, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            search.child?.instance?.let { searchComponent ->
                ui.search.Content(searchComponent, Modifier.fillMaxSize())
            }
        }
        if (search.child == null && ((boardState as? BoardUiState.Content)?.selectedCard == null || (active !is RootComponent.Child.ProjectBoard && active !is RootComponent.Child.Board))) DroidNav(
            selected = if (search.child != null) null else when (active) {
                is RootComponent.Child.MyWeek -> DroidTab.Week
                is RootComponent.Child.Board, RootComponent.Child.ProjectList, is RootComponent.Child.ProjectBoard -> DroidTab.Projects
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
                        DroidTab.Projects -> component.showProjectList()
                        DroidTab.Inbox -> component.showInbox()
                        DroidTab.Archive -> if (active !is RootComponent.Child.Archive) component.showArchive()
                    }
                }
            },
            onVoice = {
                if (searchState?.saving != true) {
                    if (search.child != null) component.dismissSearch()
                    component.showVoice()
                }
            },
        )
    }
    if ((active is RootComponent.Child.ProjectList || active is RootComponent.Child.Board && projectId == null) && boardState is BoardUiState.Content && (boardState as BoardUiState.Content).projectDialogOpen) {
        NewProjectDialog(boardState as BoardUiState.Content, board::onIntent)
    }
    voice.child?.instance?.let { ui.voice.Content(it) }
    quickAdd.child?.instance?.let { quick ->
        ui.quickAdd.Content(quick)
    }
    (boardState as? BoardUiState.Content)?.weekSummary?.let { summary ->
        WeekSummaryDialog(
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
