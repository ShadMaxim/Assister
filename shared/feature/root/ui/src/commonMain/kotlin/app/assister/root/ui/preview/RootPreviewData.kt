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
import app.assister.root.api.RootComponent
import app.assister.root.api.SearchCommand
import app.assister.root.api.SearchCommandItem
import app.assister.root.api.SearchComponent
import app.assister.root.api.SearchDeadlineEditor
import app.assister.root.api.SearchItem
import app.assister.root.api.SearchUiState
import app.assister.root.api.WeekArchiveCard
import app.assister.root.api.WeekArchiveComponent
import app.assister.root.api.WeekArchiveItem
import app.assister.root.api.WeekArchiveState
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow

internal val previewRootProject = ProjectItem("android", "Android", true, isPinned = true)

internal val previewRootBoard = BoardUiState.Content(
    weekLabel = "W49 · 30.11–06.12",
    projects = persistentListOf(previewRootProject, ProjectItem("home", "Дом", false, ProjectColor.Blue)),
    board = BoardItem("Android", "1/2", persistentListOf(
        ColumnItem("current", "Текущая неделя", "1/2", .5f, persistentListOf(
            CardItem("release", "Подготовить релиз Compose", false, deadline = "04.12"),
            CardItem("tests", "Прогнать UI-тесты", true),
        )),
        ColumnItem("next", "Следующая неделя", "0", null, persistentListOf()),
        ColumnItem("later", "Позже", "0", null, persistentListOf()),
    ), projectId = previewRootProject.id),
    currentWeekDates = "30.11–06.12",
    nextWeekDates = "07.12–13.12",
)

internal val previewSearchItem = SearchItem(
    id = "release", title = "Подготовить релиз Compose", titleMatches = persistentListOf(11..15),
    metadata = "Android · Текущая · до 04.12 · [2/3]", projectColor = ProjectColor.Green,
    isProject = false, isDone = false,
)

internal val previewArchivedSearchItem = previewSearchItem.copy(
    id = "archived-release",
    title = "Релиз desktop",
    titleMatches = persistentListOf(0..4),
    metadata = "Android · Архив · W44",
    isDone = true,
)

internal val previewSearch = SearchUiState(
    query = "релиз",
    items = persistentListOf(previewSearchItem, previewSearchItem.copy(
        id = "record", title = "Подготовить релиз для Windows", metadata = "Android · Позже",
    )),
    selectedId = previewSearchItem.id,
    archiveHint = "В архиве ещё 1 совпадение — «Релиз desktop», W44. Нажмите ⌥A, чтобы показать.",
    commands = persistentListOf(
        SearchCommandItem(SearchCommand.ToggleDone, "Отметить выполненной"),
        SearchCommandItem(SearchCommand.MoveNext, "Перенести в «Следующая неделя»"),
        SearchCommandItem(SearchCommand.EditDeadline, "Задать дедлайн"),
        SearchCommandItem(SearchCommand.Open, "Открыть в проекте"),
    ),
)

internal val previewSearchDeadline = SearchDeadlineEditor(previewSearchItem.title, "04.12.2026", hasDeadline = true, invalid = false)

internal val previewWeekArchive = WeekArchiveState(
    projectName = "Android",
    weeks = listOf(WeekArchiveItem("2026-11-23", "23.11 — 29.11", 1, 2, 1)),
    selectedWeek = "2026-11-23",
    cards = listOf(WeekArchiveCard("prototype", "Проверить прототип", "27.11", 1)),
    selectedCard = "prototype",
    loading = false,
    returnHint = "Карточка вернётся в текущую неделю со статусом «Открыта».",
    returnEnabled = true,
)

internal val previewClosedWeek = WeekSummaryItem(
    "2026-11-23", "23.11 — 29.11", archived = 3, carried = 2, raised = 1,
    projects = persistentListOf(WeekSummaryProjectItem("Android", ProjectColor.Green, 3, 2, 1)),
)

internal fun previewWeekArchiveComponent(state: WeekArchiveState) = object : WeekArchiveComponent {
    override val uiState = MutableStateFlow(state)
    override fun selectWeek(start: String) = Unit
    override fun moveWeek(offset: Int) = Unit
    override fun selectCard(id: String) = Unit
    override fun moveCard(offset: Int) = Unit
    override fun returnCard() = Unit
}

internal fun previewRootComponent(state: BoardUiState) = object : RootComponent {
    private val board = object : BoardComponent {
        override val uiState = MutableStateFlow(state)
        override fun onIntent(intent: BoardIntent) = Unit
    }
    override val stack = MutableValue(ChildStack(active = Child.Created<String, RootComponent.Child>("board", RootComponent.Child.Board(board))))
    override val inbox = object : InboxComponent {
        override val uiState = MutableStateFlow(InboxUiState(loading = false, openCount = 1))
        override fun onIntent(intent: InboxIntent) = Unit
    }
    override val search = MutableValue(ChildSlot<String, SearchComponent>())

    override val voice = MutableValue(ChildSlot<String, app.assister.root.api.VoiceComponent>())
    override fun showVoice(activeProjectId: String?) = Unit
    override fun showCommentVoice(initialText: String, onText: (String) -> Unit) = Unit
    override fun dismissVoice() = Unit
    override val quickAdd = MutableValue(ChildSlot<String, app.assister.quickadd.api.QuickAddComponent>())
    override fun showQuickAdd(activeProjectId: String?) = Unit
    override fun dismissQuickAdd() = Unit
    override fun showSearch() = Unit
    override fun dismissSearch() = Unit
    override fun showSettings() = Unit
    override fun showArchive() = Unit
    override fun showProjects() = Unit
    override fun showAndroidProject(projectId: String) = Unit
    override fun openAndroidWeekCard(projectId: String, cardId: String) = Unit
    override fun showBoard() = Unit
    override fun showMyWeek() = Unit
    override fun showInbox() = Unit
    override fun showInboxArchive() = Unit
    override fun showWeekArchive(projectId: String, projectName: String, weekStart: String?) = Unit
}
