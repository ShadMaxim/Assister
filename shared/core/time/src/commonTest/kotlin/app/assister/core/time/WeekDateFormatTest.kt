package app.assister.core.time

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class WeekDateFormatTest {
    @Test fun formatsWeeksAcrossMonthsAndYears() {
        assertEquals("30 ноя — 6 дек", formatWeekDates(LocalDate(2026, 11, 30)))
        assertEquals("28 дек 2026 — 3 янв 2027", formatWeekDates(LocalDate(2026, 12, 28)))
        assertEquals("4 янв — 10 янв 2027", formatWeekDates(LocalDate(2027, 1, 4), includeYear = true))
    }
}
