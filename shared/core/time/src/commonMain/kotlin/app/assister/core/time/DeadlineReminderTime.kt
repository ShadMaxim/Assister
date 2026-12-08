package app.assister.core.time

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant

/** Время напоминания и конец срока в часовом поясе аккаунта. */
data class DeadlineReminderTime(val remindAt: Instant, val expiresAt: Instant)

fun deadlineReminderTime(date: LocalDate, time: LocalTime?, settings: AccountTimeZoneSettings): DeadlineReminderTime {
    fun inZone(zone: kotlinx.datetime.TimeZone): DeadlineReminderTime {
        val due = if (time != null) LocalDateTime(date, time).toInstant(zone)
            else date.plus(DatePeriod(days = 1)).atStartOfDayIn(zone)
        val reminder = if (time != null) due - 15.minutes
            else LocalDateTime(date, LocalTime(9, 0)).toInstant(zone)
        return DeadlineReminderTime(reminder, due)
    }
    val initial = inZone(settings.current)
    return if (settings.pending != null && settings.pendingFrom != null && initial.expiresAt >= settings.pendingFrom) {
        inZone(settings.pending)
    } else initial
}
