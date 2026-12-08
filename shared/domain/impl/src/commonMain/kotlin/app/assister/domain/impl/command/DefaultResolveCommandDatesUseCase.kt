package app.assister.domain.impl.command

import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.command.CommandDates
import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.DeadlineResolution
import app.assister.core.time.parseCardDeadlineInput
import app.assister.domain.api.command.PlannedWeek
import app.assister.domain.api.command.ResolveCommandDatesUseCase
import app.assister.domain.impl.week.WeekCalendar
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

@ContributesBinding(AppScope::class)
@Inject
class DefaultResolveCommandDatesUseCase(
    private val clock: Clock,
    private val timeZone: AccountTimeZoneProvider,
) : ResolveCommandDatesUseCase {
    override fun invoke(draft: CommandDraft.AddCard): CommandDates {
        val now = clock.now()
        val zone = timeZone.settings().zoneAt(now)
        val today = now.toLocalDateTime(zone).date
        val currentWeek = WeekCalendar.periodOf(today, zone).start
        val week = when (draft.plannedWeek) {
            PlannedWeek.Current -> currentWeek
            PlannedWeek.Next -> currentWeek.plus(DatePeriod(days = 7))
            null -> null
        }
        val deadline = draft.deadlineExpression?.let { resolve(it, today, week) } ?: DeadlineResolution.None
        return CommandDates(draft, week, deadline)
    }

    private fun resolve(expression: String, today: LocalDate, week: LocalDate?): DeadlineResolution {
        parseCardDeadlineInput(expression)?.let { return DeadlineResolution.Date(it.date, it.time) }
        val text = expression.trim().lowercase().replace('ё', 'е')
        val relative = when (text) { "сегодня" -> 0; "завтра" -> 1; "послезавтра" -> 2; else -> null }
        if (relative != null) return DeadlineResolution.Date(today.plus(DatePeriod(days = relative)))
        val weekday = weekdays.indexOf(text) + 1
        if (weekday > 0) {
            if (week != null) return DeadlineResolution.Date(week.plus(DatePeriod(days = weekday - 1)))
            val delta = (weekday - today.dayOfWeek.isoDayNumber + 7) % 7
            val date = today.plus(DatePeriod(days = delta))
            return if (delta == 0) DeadlineResolution.Ambiguous(listOf(date, date.plus(DatePeriod(days = 7))))
            else DeadlineResolution.Date(date)
        }
        val numeric = Regex("""(\d{1,2})\.(\d{1,2})(?:\.(\d{4}))?""").matchEntire(text)
        val words = Regex("""(\d{1,2})\s+([а-я]+)(?:\s+(\d{4}))?""").matchEntire(text)
        val day = (numeric ?: words)?.groupValues?.get(1)?.toIntOrNull()
        val month = numeric?.groupValues?.get(2)?.toIntOrNull() ?: words?.groupValues?.get(2)?.let { months.indexOf(it).takeIf { n -> n >= 0 }?.plus(1) }
        val yearText = (numeric ?: words)?.groupValues?.get(3).orEmpty()
        if (day == null || month == null) return DeadlineResolution.Invalid(expression)
        val explicitYear = yearText.toIntOrNull()
        fun date(year: Int): LocalDate? = try { LocalDate(year, month, day) } catch (_: IllegalArgumentException) { null }
        if (explicitYear != null) return date(explicitYear)?.let { DeadlineResolution.Date(it) } ?: DeadlineResolution.Invalid(expression)
        // 29 февраля без года допустимо: выбираем ближайший високосный год.
        for (year in today.year..today.year + 8) {
            val candidate = date(year)
            if (candidate != null && candidate >= today) return DeadlineResolution.Date(candidate)
        }
        return DeadlineResolution.Invalid(expression)
    }
}

private val weekdays = listOf("понедельника", "вторника", "среды", "четверга", "пятницы", "субботы", "воскресенья")
private val months = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
