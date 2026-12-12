package app.assister.search.ui.preview

import app.assister.board.api.ProjectColor
import app.assister.search.api.SearchCommand
import app.assister.search.api.SearchCommandItem
import app.assister.search.api.SearchDeadlineEditor
import app.assister.search.api.SearchItem
import app.assister.search.api.SearchUiState
import kotlinx.collections.immutable.persistentListOf

val previewSearchItem = SearchItem(
    id = "release",
    title = "Подготовить релиз Compose",
    titleMatches = persistentListOf(11..15),
    metadata = "Android · Текущая · до 04.12 · [2/3]",
    projectColor = ProjectColor.Green,
    isProject = false,
    isDone = false,
)

val previewArchivedSearchItem = previewSearchItem.copy(
    id = "archived-release",
    title = "Релиз desktop",
    titleMatches = persistentListOf(0..4),
    metadata = "Android · Архив · 26 окт — 1 ноя 2026",
    isDone = true,
)

val previewSearch = SearchUiState(
    query = "релиз",
    items = persistentListOf(previewSearchItem, previewSearchItem.copy(
        id = "record", title = "Подготовить релиз для Windows", metadata = "Android · Позже",
    )),
    selectedId = previewSearchItem.id,
    archiveHint = "В архиве ещё 1 совпадение — «Релиз desktop», 26 окт — 1 ноя 2026. Нажмите ⌥A, чтобы показать.",
    commands = persistentListOf(
        SearchCommandItem(SearchCommand.ToggleDone, "Отметить выполненной"),
        SearchCommandItem(SearchCommand.MoveNext, "Перенести в «Следующая неделя»"),
        SearchCommandItem(SearchCommand.EditDeadline, "Задать дедлайн"),
        SearchCommandItem(SearchCommand.Open, "Открыть в проекте"),
    ),
)

val previewSearchDeadline = SearchDeadlineEditor(previewSearchItem.title, "04.12.2026", hasDeadline = true, invalid = false)
