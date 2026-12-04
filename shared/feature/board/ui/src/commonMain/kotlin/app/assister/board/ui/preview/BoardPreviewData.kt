package app.assister.board.ui.preview

import app.assister.board.api.ArchiveComponent
import app.assister.board.api.ArchiveUiState
import app.assister.board.api.ArchivedProjectItem
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.CardDetailsItem
import app.assister.board.api.CardItem
import app.assister.board.api.CardLinkEntry
import app.assister.board.api.CardTimelineItem
import app.assister.board.api.ChecklistEntry
import app.assister.board.api.ColumnItem
import app.assister.board.api.LabelOption
import app.assister.board.api.ProjectColor
import app.assister.board.api.ProjectItem
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow

internal val previewBoardCard = CardItem(
    id = "release",
    title = "Подготовить релиз Compose",
    isDone = false,
    deadline = "04.12",
    checklistDone = 2,
    checklistTotal = 3,
    commentCount = 1,
)

internal val previewBoardColumn = ColumnItem(
    id = "current",
    title = "Текущая неделя",
    counter = "1/2",
    progress = .5f,
    cards = persistentListOf(previewBoardCard, CardItem("tests", "Прогнать UI-тесты", isDone = true)),
)

internal val previewCustomColumn = ColumnItem(
    "review", "На проверке", "0", progress = null, cards = persistentListOf(), isCustom = true,
)

internal val previewBoard = BoardItem(
    projectName = "Android",
    progressLabel = "1/2",
    columns = persistentListOf(
        previewBoardColumn,
        ColumnItem("next", "Следующая неделя", "1", null, persistentListOf(CardItem("demo", "Записать демо", false))),
        previewCustomColumn,
    ),
    projectId = "android",
)

internal val previewBoardState = BoardUiState.Content(
    weekLabel = "W49 · 30.11–06.12",
    projects = persistentListOf(ProjectItem("android", "Android", true, isPinned = true), ProjectItem("home", "Дом", false, ProjectColor.Blue)),
    board = previewBoard,
    currentWeekDates = "30.11–06.12",
    nextWeekDates = "07.12–13.12",
    timeUntilClose = "4 д 6 ч",
)

internal val previewChecklistEntry = ChecklistEntry("docs", "Обновить документацию", false)

internal val previewCardDetails = CardDetailsItem(
    id = previewBoardCard.id,
    title = previewBoardCard.title,
    projectName = previewBoard.projectName,
    columnName = previewBoardColumn.title,
    columnId = previewBoardColumn.id,
    isDone = false,
    deadline = "2026-12-04",
    description = "Проверить сборку, обновить документацию и подготовить заметки к релизу.",
    checklist = persistentListOf(ChecklistEntry("test", "Прогнать тесты", true), previewChecklistEntry),
    labels = persistentListOf(LabelOption("release", "Релиз", true), LabelOption("desktop", "Desktop", false)),
    links = persistentListOf(CardLinkEntry("notes", "Заметки к релизу", "https://example.com/release")),
    timeline = persistentListOf(
        CardTimelineItem("created", "Создана", "Вы", "30.11", false),
        CardTimelineItem("comment", "Сборка готова к проверке.", "Вы", "01.12", true),
    ),
)

internal val previewArchivedProject = ArchivedProjectItem("prototype", "Первый прототип", "26.11.2026")
internal val previewArchive = ArchiveUiState(projects = listOf(previewArchivedProject))

internal fun previewBoardComponent(state: BoardUiState) = object : BoardComponent {
    override val uiState = MutableStateFlow(state)
    override fun onIntent(intent: BoardIntent) = Unit
}

internal fun previewArchiveComponent(state: ArchiveUiState) = object : ArchiveComponent {
    override val uiState = MutableStateFlow(state)
    override fun restore(projectId: String) = Unit
    override fun requestDelete(projectId: String) = Unit
    override fun cancelDelete() = Unit
    override fun confirmDelete() = Unit
    override fun close() = Unit
}
