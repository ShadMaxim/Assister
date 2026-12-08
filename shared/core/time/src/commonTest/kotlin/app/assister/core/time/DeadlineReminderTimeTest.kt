package app.assister.core.time

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

class DeadlineReminderTimeTest {
    @Test
    fun timedDeadlineRemindsFifteenMinutesBeforeInAccountZone() {
        val result = deadlineReminderTime(LocalDate(2026, 12, 8), LocalTime(14, 30), AccountTimeZoneSettings(TimeZone.of("Europe/Minsk")))
        assertEquals(Instant.parse("2026-12-08T11:15:00Z"), result.remindAt)
        assertEquals(Instant.parse("2026-12-08T11:30:00Z"), result.expiresAt)
    }

    @Test
    fun dateOnlyRemindsAtNineAndExpiresAtNextDay() {
        val result = deadlineReminderTime(LocalDate(2026, 12, 8), null, AccountTimeZoneSettings(TimeZone.of("Europe/Minsk")))
        assertEquals(Instant.parse("2026-12-08T06:00:00Z"), result.remindAt)
        assertEquals(Instant.parse("2026-12-08T21:00:00Z"), result.expiresAt)
    }

    @Test
    fun usesScheduledAccountZoneChangeForFutureDeadline() {
        val settings = AccountTimeZoneSettings(TimeZone.of("Europe/Minsk"), TimeZone.UTC, Instant.parse("2026-12-07T21:00:00Z"))
        val result = deadlineReminderTime(LocalDate(2026, 12, 8), LocalTime(14, 30), settings)
        assertEquals(Instant.parse("2026-12-08T14:15:00Z"), result.remindAt)
    }

    @Test
    fun dateOnlyEndOfDayAccountsForDaylightSavingChange() {
        val result = deadlineReminderTime(LocalDate(2026, 3, 29), null, AccountTimeZoneSettings(TimeZone.of("Europe/Berlin")))
        assertEquals(Instant.parse("2026-03-29T07:00:00Z"), result.remindAt)
        assertEquals(Instant.parse("2026-03-29T22:00:00Z"), result.expiresAt)
    }
}
