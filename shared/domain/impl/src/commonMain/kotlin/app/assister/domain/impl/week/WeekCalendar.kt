package app.assister.domain.impl.week

import app.assister.domain.api.model.WeekPeriod
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/**
 * Календарь плановых недель. Неделя начинается в понедельник 00:00 в часовом поясе аккаунта
 * (см. раздел «Закрытие недели» в PRODUCT_SPEC.md). Чистые функции без системного времени.
 */
object WeekCalendar {

    fun periodAt(instant: Instant, timeZone: TimeZone): WeekPeriod =
        periodOf(instant.toLocalDateTime(timeZone).date, timeZone)

    fun periodOf(date: LocalDate, timeZone: TimeZone): WeekPeriod {
        val start = date.minus(DatePeriod(days = date.dayOfWeek.isoDayNumber - DayOfWeek.MONDAY.isoDayNumber))
        val end = start.plus(DatePeriod(days = 6))
        return WeekPeriod(
            number = isoWeekNumber(start),
            start = start,
            end = end,
            // atStartOfDayIn учитывает переходы времени: если полночь в этот день пропущена,
            // берётся первый существующий момент суток.
            closesAt = start.plus(DatePeriod(days = 7)).atStartOfDayIn(timeZone),
        )
    }

    /** Номер недели по ISO 8601: неделя принадлежит году, на который приходится её четверг. */
    private fun isoWeekNumber(monday: LocalDate): Int {
        val thursday = monday.plus(DatePeriod(days = 3))
        return (thursday.dayOfYear - 1) / 7 + 1
    }
}
