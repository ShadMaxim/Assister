package app.assister.root.ui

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
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.ui.ArchiveContent
import app.assister.board.ui.BoardContent
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.ui.InboxContent
import app.assister.root.api.RootComponent
import app.assister.root.ui.preview.previewRootBoard
import app.assister.root.ui.preview.previewRootComponent
import app.assister.week.ui.MyWeekContent
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import kotlinx.collections.immutable.persistentListOf

private object RootContentDimens {
    val spacingS = AssisterSpacing.s
}

@Composable
fun RootContent(component: RootComponent, modifier: Modifier = Modifier) {
    val stack by component.stack.subscribeAsState()
    val search by component.search.subscribeAsState()
    val quickAdd by component.quickAdd.subscribeAsState()
    val voice by component.voice.subscribeAsState()
    val board = (stack.items.first { it.instance is RootComponent.Child.Board }.instance as RootComponent.Child.Board).component
    val state by board.uiState.collectAsState()
    val archiveSelected = stack.active.instance is RootComponent.Child.Archive
    val inboxSelected = stack.active.instance is RootComponent.Child.Inbox
    val inboxState = component.inbox.uiState.collectAsState()
    val inboxOpenCount by remember(inboxState) { derivedStateOf { inboxState.value.openCount } }
    val onBoardIntent: (BoardIntent) -> Unit = { intent ->
        if (intent is BoardIntent.SelectProject || intent == BoardIntent.OpenProjectDialog) component.showBoard()
        board.onIntent(intent)
    }
    val activeWeekArchive = (stack.active.instance as? RootComponent.Child.WeekArchive)?.component
    val activeMyWeek = (stack.active.instance as? RootComponent.Child.MyWeek)?.component
    val selectedProject = (state as? BoardUiState.Content)?.projects?.firstOrNull { it.isSelected }
    DesktopShell(
        state, onBoardIntent, modifier.fillMaxSize(), archiveSelected, component::showArchive,
        onSearch = component::showSearch,
        onVoice = { component.showVoice(selectedProject?.id) },
        onQuickAdd = { component.showQuickAdd(selectedProject?.id) },
        onShowWeekArchive = selectedProject?.let { project -> { week -> component.showWeekArchive(project.id, project.name, week) } },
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
    ) {
        Children(stack = stack, modifier = Modifier.fillMaxSize()) { child ->
            when (val instance = child.instance) {
                RootComponent.Child.Projects, is RootComponent.Child.AndroidBoard -> Unit
                is RootComponent.Child.Settings -> SettingsContent(instance.component)
                is RootComponent.Child.Board -> Column(Modifier.fillMaxSize()) {
                    if (selectedProject != null) {
                        Text("Архив недели", Modifier.clickable { component.showWeekArchive(selectedProject.id, selectedProject.name) }
                            .padding(RootContentDimens.spacingS), style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
                    }
                    BoardContent(instance.component, Modifier.weight(1f).fillMaxWidth()) { draft, onText -> component.showCommentVoice(draft, onText) }
                }
                is RootComponent.Child.Archive -> ArchiveContent(
                    instance.component, component::showBoard, Modifier.fillMaxSize(), instance.selectedProjectId,
                )
                is RootComponent.Child.WeekArchive -> WeekArchiveContent(instance.component, { if (instance.component.uiState.value.isInbox) component.showInbox() else component.showBoard() }, Modifier.fillMaxSize())
                is RootComponent.Child.MyWeek -> MyWeekContent(instance.component, Modifier.fillMaxSize())
                is RootComponent.Child.Inbox -> Column(Modifier.fillMaxSize()) {
                    Text("Архив входящих", Modifier.clickable { component.showInboxArchive() }.padding(RootContentDimens.spacingS),
                        style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
                    InboxContent(instance.component, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
    search.child?.instance?.let { searchComponent ->
        SearchDialog(searchComponent, component::dismissSearch) { text ->
            component.dismissSearch()
            component.showQuickAdd(selectedProject?.id)
            component.quickAdd.value.child?.instance?.onIntent(app.assister.quickadd.api.QuickAddIntent.EditText(text))
        }
    }
    voice.child?.instance?.let { VoiceDialog(it) }
}

@Composable
@Preview(name = "Главное окно с доской", widthDp = 1250, heightDp = 800)
private fun RootContent_BoardPreview() {
    AssisterPreview(padding = 0.dp) {
        RootContent(remember { previewRootComponent(previewRootBoard) }, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Первый запуск", widthDp = 1050, heightDp = 680)
private fun RootContent_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        RootContent(remember { previewRootComponent(previewRootBoard.copy(board = null, projects = persistentListOf())) }, Modifier.fillMaxSize())
    }
}
