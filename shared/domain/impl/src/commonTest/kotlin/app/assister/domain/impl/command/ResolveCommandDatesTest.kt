package app.assister.domain.impl.command

import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.command.CommandInputMode
import app.assister.domain.api.command.CommandParseResult
import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.DeadlineResolution
import app.assister.domain.api.command.PlannedWeek
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class ResolveCommandDatesTest {
    private fun resolve(instant: String, expression: String? = null, week: PlannedWeek? = null, zone: String = "Europe/Minsk") =
        DefaultResolveCommandDatesUseCase(object : Clock { override fun now() = Instant.parse(instant) }, AccountTimeZoneProvider { TimeZone.of(zone) })(CommandDraft.AddCard("Задача", plannedWeek = week, deadlineExpression = expression))
    private fun date(value: String) = DeadlineResolution.Date(LocalDate.parse(value))

    @Test fun corpusAndBoundaries() {
        assertEquals(date("2026-12-03"), resolve("2026-11-26T09:00:00Z", "четверга", PlannedWeek.Next).deadline)
        assertEquals(date("2026-11-27"), resolve("2026-11-26T09:00:00Z", "пятницы").deadline)
        assertEquals(DeadlineResolution.Ambiguous(listOf(LocalDate.parse("2026-11-27"), LocalDate.parse("2026-12-04"))), resolve("2026-11-27T09:00:00Z", "пятницы").deadline)
        assertEquals(LocalDate.parse("2026-11-30"), resolve("2026-11-29T09:00:00Z", week = PlannedWeek.Next).weekStart)
        assertEquals(LocalDate.parse("2026-12-07"), resolve("2026-11-30T09:00:00Z", week = PlannedWeek.Next).weekStart)
        assertEquals(LocalDate.parse("2027-01-04"), resolve("2026-12-31T09:00:00Z", week = PlannedWeek.Next).weekStart)
        assertEquals(date("2026-12-05"), resolve("2026-11-26T09:00:00Z", "5 декабря", PlannedWeek.Next).deadline)
    }

    @Test fun pickerExpressionKeepsOptionalTime() {
        assertEquals(DeadlineResolution.Date(LocalDate(2026, 12, 7), kotlinx.datetime.LocalTime(14, 30)),
            resolve("2026-11-26T09:00:00Z", "07.12.2026 14:30").deadline)
        assertEquals(DeadlineResolution.Invalid("07.12.2026 25:00"),
            resolve("2026-11-26T09:00:00Z", "07.12.2026 25:00").deadline)
    }

    @Test fun parsedCommandKeepsIndependentDateAndWeek() {
        val parsed = DefaultParseCommandUseCase()("Добавь демо на следующую неделю до 5 декабря", CommandInputMode.Explicit) as CommandParseResult.Parsed
        val result = DefaultResolveCommandDatesUseCase(object : Clock { override fun now() = Instant.parse("2026-11-26T09:00:00Z") }, AccountTimeZoneProvider { TimeZone.of("Europe/Minsk") })(parsed.draft as CommandDraft.AddCard)
        assertEquals(LocalDate.parse("2026-11-30"), result.weekStart)
        assertEquals(date("2026-12-05"), result.deadline)
        assertEquals("Демо", result.draft.title)
    }

    @Test fun datesAndErrorsPreserveDraft() {
        assertEquals(date("2027-01-05"), resolve("2026-01-10T09:00:00Z", "5 января").deadline)
        assertEquals(date("2028-02-29"), resolve("2027-03-01T09:00:00Z", "29.02").deadline)
        assertEquals(date("2026-12-01"), resolve("2026-11-30T22:00:00Z", "сегодня").deadline)
        assertEquals(date("2026-12-02"), resolve("2026-11-30T22:00:00Z", "завтра").deadline)
        val invalid = resolve("2026-11-26T09:00:00Z", "31 февраля", PlannedWeek.Next)
        assertEquals(DeadlineResolution.Invalid("31 февраля"), invalid.deadline)
        assertEquals("Задача", invalid.draft.title)
        assertEquals(LocalDate.parse("2026-11-30"), invalid.weekStart)
    }
}
