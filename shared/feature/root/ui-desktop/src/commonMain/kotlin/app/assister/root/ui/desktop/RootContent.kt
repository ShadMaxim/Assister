package app.assister.root.ui.desktop

import app.assister.root.ui.*
import androidx.compose.runtime.CompositionLocalProvider
import app.assister.settings.api.LocalSyncSection
import app.assister.sync.api.SyncPlacement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.board.api.BoardUiState
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.api.RootComponent
import app.assister.root.ui.preview.previewRootBoard
import app.assister.root.ui.preview.previewRootComponent
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import kotlinx.collections.immutable.persistentListOf

private object RootContentDimens {
    val spacingS = AssisterSpacing.s
}

@Composable
internal fun RootContent(component: RootComponent, ui: DesktopRootUi, modifier: Modifier = Modifier) {
    val stack by component.stack.subscribeAsState()
    val search by component.search.subscribeAsState()
    val quickAdd by component.quickAdd.subscribeAsState()
    val voice by component.voice.subscribeAsState()
    val board = component.board
    val state by board.uiState.collectAsState()
    val archiveSelected = stack.active.instance is RootComponent.Child.Archive
    val inboxSelected = stack.active.instance is RootComponent.Child.Inbox
    val inboxState = component.inbox.uiState.collectAsState()
    val inboxOpenCount by remember(inboxState) { derivedStateOf { inboxState.value.openCount } }
    val activeWeekArchive = (stack.active.instance as? RootComponent.Child.WeekArchive)?.component
    val activeMyWeek = (stack.active.instance as? RootComponent.Child.MyWeek)?.component
    val selectedProject = (state as? BoardUiState.Content)?.projects?.firstOrNull { it.isSelected }
    val sync = component.sync
    val syncSection: @Composable () -> Unit = { if (sync != null) ui.sync.Content(sync, SyncPlacement.Settings) }
    Shell(
        summarySync = sync,
        syncStatus = if (sync == null) null else ({ ui.sync.Content(sync, SyncPlacement.Status) }),
        state = state,
        onIntent = component::onBoardIntent,
        modifier = modifier.fillMaxSize(),
        archiveSelected = archiveSelected,
        onShowArchive = component::showArchive,
        onSearch = component::showSearch,
        onVoice = component::showVoice,
        onQuickAdd = component::showQuickAdd,
        onShowWeekArchive = selectedProject?.let { { week -> component.showActiveProjectWeekArchive(week) } },
        onMoveWeek = activeWeekArchive?.let { archive -> { offset -> archive.moveWeek(offset) } },
        onMoveArchiveCard = activeWeekArchive?.let { archive -> { offset -> archive.moveCard(offset) } },
        onReturnArchiveCard = activeWeekArchive?.let { archive -> { archive.returnCard() } },
        onShowBoard = component::showBoard,
        myWeekSelected = activeMyWeek != null,
        onShowMyWeek = component::showMyWeek,
        onMyWeekIntent = activeMyWeek?.let { week -> week::onIntent },
        inboxSelected = inboxSelected,
        inboxOpenCount = inboxOpenCount,
        onShowInbox = component::showInbox,
        settingsSelected = stack.active.instance is RootComponent.Child.Settings,
        onShowSettings = component::showSettings,
        content = {
            Children(stack = stack, modifier = Modifier.fillMaxSize()) { child ->
                when (val instance = child.instance) {
                    RootComponent.Child.ProjectList, is RootComponent.Child.ProjectBoard -> Unit
                    is RootComponent.Child.Settings -> CompositionLocalProvider(LocalSyncSection provides syncSection) {
                        ui.settings.Content(instance.component)
                    }
                    is RootComponent.Child.Board -> Column(Modifier.fillMaxSize()) {
                        if (selectedProject != null) {
                            Text(
                                text = "Архив недели",
                                modifier = Modifier.clickable { component.showActiveProjectWeekArchive() }
                                    .padding(RootContentDimens.spacingS),
                                style = AssisterTheme.typography.body,
                                color = AssisterTheme.colors.textMuted,
                            )
                        }
                        ui.board.Content(instance.component, Modifier.weight(1f).fillMaxWidth())
                    }
                    is RootComponent.Child.Archive -> ui.archive.Content(instance.component, instance.selectedProjectId, Modifier.fillMaxSize())
                    is RootComponent.Child.WeekArchive -> ui.weekArchive.Content(instance.component, Modifier.fillMaxSize())
                    is RootComponent.Child.MyWeek -> ui.myWeek.Content(instance.component, Modifier.fillMaxSize())
                    is RootComponent.Child.Inbox -> Column(Modifier.fillMaxSize()) {
                        Text(
                            text = "Архив входящих",
                            modifier = Modifier.clickable { component.showInboxArchive() }.padding(RootContentDimens.spacingS),
                            style = AssisterTheme.typography.body,
                            color = AssisterTheme.colors.textMuted,
                        )
                        ui.inbox.Content(instance.component, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        },
    )
    if (sync != null) ui.sync.Content(sync, SyncPlacement.Dialog)
    search.child?.instance?.let { searchComponent ->
        ui.search.Content(searchComponent)
    }
    voice.child?.instance?.let { ui.voice.Content(it) }
}

@Composable
@Preview(name = "Главное окно с доской", widthDp = 1250, heightDp = 800)
private fun RootContent_BoardPreview() {
    AssisterPreview(padding = 0.dp) {
        RootContent(remember { previewRootComponent(previewRootBoard) }, previewDesktopRootUi, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Первый запуск", widthDp = 1050, heightDp = 680)
private fun RootContent_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        RootContent(remember { previewRootComponent(previewRootBoard.copy(board = null, projects = persistentListOf())) }, previewDesktopRootUi, Modifier.fillMaxSize())
    }
}
