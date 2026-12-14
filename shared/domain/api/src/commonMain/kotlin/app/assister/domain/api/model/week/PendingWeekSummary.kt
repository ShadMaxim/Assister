package app.assister.domain.api.model.week

import kotlinx.datetime.LocalDate

/** Итоги закрытой недели, которые пользователь ещё не подтвердил. */
data class PendingWeekSummary(
    val weekStart: LocalDate,
    val archived: Int,
    val carried: Int,
    val raised: Int,
    val projects: List<PendingSummaryProject> = emptyList(),
    val mostCarried: List<PendingSummaryCard> = emptyList(),
    val confirmed: Boolean = true,
    val cloud: Boolean = false,
)

data class PendingSummaryProject(
    val id: String,
    val name: String,
    val color: String,
    val archived: Int,
    val carried: Int,
    val raised: Int,
)

data class PendingSummaryCard(
    val id: String,
    val title: String,
    val projectName: String,
    val carryCount: Int,
)
