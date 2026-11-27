package app.assister.domain.impl.week

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class WeekCalendarTest {
    private val minsk = TimeZone.of("Europe/Minsk")

    @Test
    fun saturdayBelongsToWeekStartingOnMonday() {
        val period = WeekCalendar.periodOf(LocalDate(2026, 11, 28), minsk)

        assertEquals(48, period.number)
        assertEquals(LocalDate(2026, 11, 23), period.start)
        assertEquals(LocalDate(2026, 11, 29), period.end)
        assertEquals(LocalDateTime(2026, 11, 30, 0, 0).toInstant(minsk), period.closesAt)
    }

    @Test
    fun mondayMidnightStartsNewWeek() {
        val sundayLastSecond = LocalDateTime(2026, 11, 29, 23, 59, 59).toInstant(minsk)
        val mondayMidnight = LocalDateTime(2026, 11, 30, 0, 0).toInstant(minsk)

        assertEquals(48, WeekCalendar.periodAt(sundayLastSecond, minsk).number)
        assertEquals(49, WeekCalendar.periodAt(mondayMidnight, minsk).number)
    }

    @Test
    fun boundaryUsesAccountTimeZoneNotUtc() {
        // 22:30 UTC в воскресенье — уже понедельник 01:30 в Минске.
        val instant = Instant.parse("2026-11-29T22:30:00Z")

        assertEquals(49, WeekCalendar.periodAt(instant, minsk).number)
        assertEquals(48, WeekCalendar.periodAt(instant, TimeZone.UTC).number)
    }

    @Test
    fun weekCrossingNewYearKeepsIsoNumbering() {
        // 2026 год по ISO содержит 53 недели: неделя 28.12.2026–03.01.2027 — последняя.
        assertEquals(53, WeekCalendar.periodOf(LocalDate(2027, 1, 1), minsk).number)
        assertEquals(1, WeekCalendar.periodOf(LocalDate(2027, 1, 4), minsk).number)
    }

    @Test
    fun closingMomentSurvivesDaylightSavingChange() {
        val berlin = TimeZone.of("Europe/Berlin")
        // В ночь на 29.03.2026 Берлин переходит на летнее время; закрытие — пн 30.03 00:00 CEST.
        val period = WeekCalendar.periodOf(LocalDate(2026, 3, 29), berlin)

        assertEquals(Instant.parse("2026-03-29T22:00:00Z"), period.closesAt)
    }
}
