package app.assister.domain.impl.week

import app.assister.core.time.AccountTimeZoneSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class AccountWeekCalendarTest {
    private val minsk = TimeZone.of("Europe/Minsk")
    private val la = TimeZone.of("America/Los_Angeles")
    private val tokyo = TimeZone.of("Asia/Tokyo")
    /** Понедельник 30.11.2026 00:00 по Минску. */
    private val boundary = Instant.parse("2026-11-29T21:00:00Z")

    @Test fun withoutChangeMatchesWeekCalendar() {
        val settings = AccountTimeZoneSettings(minsk)
        val instant = Instant.parse("2026-12-02T10:00:00Z")
        assertEquals(WeekCalendar.periodAt(instant, minsk), AccountWeekCalendar.periodAt(settings, instant))
        assertEquals(WeekCalendar.periodOf(LocalDate(2026, 11, 30), minsk), AccountWeekCalendar.periodOf(settings, LocalDate(2026, 11, 30)))
    }

    @Test fun westwardChangeMakesLongerTransitionWeekWithoutGoingBack() {
        val settings = AccountTimeZoneSettings(minsk, la, boundary)
        val before = AccountWeekCalendar.periodAt(settings, boundary - kotlin.time.Duration.parse("1s"))
        assertEquals(LocalDate(2026, 11, 23), before.start); assertEquals(boundary, before.closesAt)
        // На старой границе в Лос-Анджелесе ещё воскресенье, но неделя уже следующая.
        val transition = AccountWeekCalendar.periodAt(settings, boundary)
        assertEquals(LocalDate(2026, 11, 30), transition.start)
        assertEquals(Instant.parse("2026-12-07T08:00:00Z"), transition.closesAt)
        assertEquals(transition, AccountWeekCalendar.periodOf(settings, LocalDate(2026, 11, 30)))
        assertEquals(LocalDate(2026, 12, 7), AccountWeekCalendar.periodAt(settings, Instant.parse("2026-12-07T08:00:00Z")).start)
        assertEquals(boundary, AccountWeekCalendar.periodOf(settings, LocalDate(2026, 11, 23)).closesAt)
    }

    @Test fun eastwardChangeMakesShorterTransitionWeek() {
        val settings = AccountTimeZoneSettings(minsk, tokyo, boundary)
        val transition = AccountWeekCalendar.periodAt(settings, boundary)
        assertEquals(LocalDate(2026, 11, 30), transition.start)
        assertEquals(Instant.parse("2026-12-06T15:00:00Z"), transition.closesAt)
    }

    @Test fun transitionWeekUsesNewZoneDaylightSavingRules() {
        // Минск → Лос-Анджелес с 08.03.2027; 14.03 в Лос-Анджелесе переход на летнее время (UTC−7).
        val settings = AccountTimeZoneSettings(minsk, la, Instant.parse("2027-03-07T21:00:00Z"))
        val transition = AccountWeekCalendar.periodOf(settings, LocalDate(2027, 3, 8))
        assertEquals(Instant.parse("2027-03-15T07:00:00Z"), transition.closesAt)
        assertEquals(transition, AccountWeekCalendar.periodAt(settings, Instant.parse("2027-03-10T00:00:00Z")))
    }
}
