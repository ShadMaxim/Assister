package app.assister.core.time

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CardDeadlineInputTest {
    @Test fun parsesDateAndOptionalTimeAndRejectsInvalidValues() {
        val date = LocalDate(2026, 12, 7)
        assertEquals(CardDeadlineInput(date), parseCardDeadlineInput("07.12.2026"))
        val timed = CardDeadlineInput(date, LocalTime(14, 30))
        assertEquals(timed, parseCardDeadlineInput("07.12.2026 14:30"))
        assertEquals("2026-12-07T14:30", timed.toIsoString())
        assertEquals(timed, parseIsoCardDeadline("2026-12-07T14:30"))
        assertEquals("07.12.2026 14:30", formatCardDeadlineInput(timed))
        assertNull(parseCardDeadlineInput("07.12.2026 24:00"))
        assertNull(parseCardDeadlineInput("31.02.2026 12:00"))
        assertNull(parseIsoCardDeadline("2026-12-07T25:00"))
    }
    @Test fun overdueUsesAccountZoneAndHandlesRepeatedHour() {
        val zone = kotlinx.datetime.TimeZone.of("Europe/Berlin")
        val date = LocalDate(2026, 10, 25)
        val now = kotlin.time.Instant.parse("2026-10-25T01:15:00Z")
        assertEquals(true, isCardDeadlineOverdue(date, LocalTime(2, 30), now, zone))
        assertEquals(false, isCardDeadlineOverdue(date, null, now, zone))
        assertEquals(true, isCardDeadlineOverdue(LocalDate(2026, 10, 24), null, now, zone))
    }

}
