package app.assister.weekarchive.ui.preview

import app.assister.weekarchive.api.WeekArchiveCard
import app.assister.weekarchive.api.WeekArchiveComponent
import app.assister.weekarchive.api.WeekArchiveItem
import app.assister.weekarchive.api.WeekArchiveState
import kotlinx.coroutines.flow.MutableStateFlow

val previewWeekArchive = WeekArchiveState(
    projectName = "Android",
    weeks = listOf(WeekArchiveItem(start = "2026-11-23", dates = "23 ноя — 29 ноя 2026", archived = 1, carried = 2, raised = 1)),
    selectedWeek = "2026-11-23",
    cards = listOf(WeekArchiveCard(id = "prototype", title = "Проверить прототип", doneAt = "27.11", carryCount = 1)),
    selectedCard = "prototype",
    loading = false,
    returnHint = "Карточка вернётся в текущую неделю со статусом «Открыта».",
    returnEnabled = true,
)

fun previewWeekArchiveComponent(state: WeekArchiveState) = object : WeekArchiveComponent {
    override val uiState = MutableStateFlow(state)
    override fun selectWeek(start: String) = Unit
    override fun moveWeek(offset: Int) = Unit
    override fun selectCard(id: String) = Unit
    override fun moveCard(offset: Int) = Unit
    override fun returnCard() = Unit
    override fun close() = Unit
}
