package app.assister.domain.api.model.week

import kotlinx.datetime.LocalDate

/** Итоги закрытой недели, которые пользователь ещё не подтвердил. */
data class PendingWeekSummary(
    val weekStart: LocalDate,
    val archived: Int,
    val carried: Int,
    val raised: Int,
)
