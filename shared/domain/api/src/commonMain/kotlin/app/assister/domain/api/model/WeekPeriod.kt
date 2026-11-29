package app.assister.domain.api.model

import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/**
 * Плановая неделя: с понедельника [start] по воскресенье [end] в часовом поясе аккаунта.
 * [number] — номер недели по ISO 8601, [closesAt] — момент закрытия, понедельник 00:00 следующей недели.
 */
data class WeekPeriod(
    val number: Int,
    val start: LocalDate,
    val end: LocalDate,
    val closesAt: Instant,
)


/** Обработанный период и время до его границы. */
data class CurrentWeekState(
    val period: WeekPeriod,
    val timeUntilClose: kotlin.time.Duration,
)
