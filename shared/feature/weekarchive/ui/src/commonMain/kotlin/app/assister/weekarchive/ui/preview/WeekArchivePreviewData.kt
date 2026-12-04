package app.assister.weekarchive.ui.preview

import app.assister.weekarchive.api.WeekArchiveCard
import app.assister.weekarchive.api.WeekArchiveComponent
import app.assister.weekarchive.api.WeekArchiveItem
import app.assister.weekarchive.api.WeekArchiveState
import kotlinx.coroutines.flow.MutableStateFlow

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

internal fun previewWeekArchiveComponent(state: WeekArchiveState) = object : WeekArchiveComponent {
    override val uiState = MutableStateFlow(state)
    override fun selectWeek(start: String) = Unit
    override fun moveWeek(offset: Int) = Unit
    override fun selectCard(id: String) = Unit
    override fun moveCard(offset: Int) = Unit
    override fun returnCard() = Unit
    override fun close() = Unit
}
