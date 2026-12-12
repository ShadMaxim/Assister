package app.assister.root.ui.preview

import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import app.assister.board.api.WeekSummaryItem
import app.assister.board.api.WeekSummaryProjectItem
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState
import app.assister.quickadd.api.QuickAddComponent
import app.assister.root.api.RootComponent
import app.assister.search.api.SearchComponent
import app.assister.voice.api.VoiceComponent
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import app.assister.board.api.WeekSummaryCardItem

val previewRootProject = ProjectItem("android", "Android", true, isPinned = true)

val previewRootBoard = BoardUiState.Content(
    weekLabel = "30 ноя — 6 дек",
    projects = persistentListOf(previewRootProject, ProjectItem("home", "Дом", false, ProjectColor.Blue)),
    board = BoardItem(
        projectName = "Android",
        progressLabel = "1/2",
        columns = persistentListOf(
            ColumnItem("current", "Текущая неделя", "1/2", .5f, persistentListOf(
                CardItem("release", "Подготовить релиз Compose", false, deadline = "04.12"),
                CardItem("tests", "Прогнать UI-тесты", true),
            )),
            ColumnItem("next", "Следующая неделя", "0", null, persistentListOf()),
            ColumnItem("later", "Позже", "0", null, persistentListOf()),
        ),
        projectId = previewRootProject.id,
    ),
    currentWeekDates = "30.11–06.12",
    nextWeekDates = "07.12–13.12",
)

val previewClosedWeek = WeekSummaryItem(
    weekStart = "2026-11-23",
    dates = "23.11 — 29.11",
    archived = 3,
    carried = 2,
    raised = 1,
    projects = persistentListOf(WeekSummaryProjectItem("Android", ProjectColor.Green, 3, 2, 1)),
)

fun previewRootComponent(state: BoardUiState): RootComponent = PreviewRootComponent(
    board = object : BoardComponent {
        override val uiState = MutableStateFlow(state)
        override fun onIntent(intent: BoardIntent) = Unit
    },
    inbox = object : InboxComponent {
        override val uiState = MutableStateFlow(InboxUiState(loading = false, openCount = 1))
        override fun onIntent(intent: InboxIntent) = Unit
    },
)

/** Корень для превью и тестов оболочки: на экране доска, переходы ничего не делают. */
open class PreviewRootComponent(
    override val board: BoardComponent,
    override val inbox: InboxComponent,
) : RootComponent {
    override val stack: Value<ChildStack<*, RootComponent.Child>> =
        MutableValue(ChildStack(active = Child.Created<String, RootComponent.Child>("board", RootComponent.Child.Board(board))))
    override val search: Value<ChildSlot<*, SearchComponent>> = MutableValue(ChildSlot<String, SearchComponent>())
    override val quickAdd: Value<ChildSlot<*, QuickAddComponent>> = MutableValue(ChildSlot<String, QuickAddComponent>())
    override val voice: Value<ChildSlot<*, VoiceComponent>> = MutableValue(ChildSlot<String, VoiceComponent>())
    override fun onBoardIntent(intent: BoardIntent) = Unit
    override fun showVoice() = Unit
    override fun showGlobalVoice() = Unit
    override fun dismissVoice() = Unit
    override fun showSearch() = Unit
    override fun dismissSearch() = Unit
    override fun editSearchCommand(text: String) = Unit
    override fun showQuickAdd() = Unit
    override fun showGlobalQuickAdd() = Unit
    override fun dismissQuickAdd() = Unit
    override fun showBoard() = Unit
    override fun showProjectList() = Unit
    override fun showProject(projectId: String) = Unit
    override fun openCard(projectId: String, cardId: String) = Unit
    override fun showMyWeek() = Unit
    override fun showInbox() = Unit
    override fun showInboxArchive() = Unit
    override fun showArchive() = Unit
    override fun showSettings() = Unit
    override fun showWeekArchive(projectId: String, projectName: String, weekStart: String?) = Unit
    override fun showActiveProjectWeekArchive(weekStart: String?) = Unit
    override fun closeWeekArchive() = Unit
}

val previewClosedWeekCarried = previewClosedWeek.copy(
    mostCarried = persistentListOf(WeekSummaryCardItem("Перенести настройки в Room", "Android", 3), WeekSummaryCardItem("Починить кран", "Дом", 2)),
)
