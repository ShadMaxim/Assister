package app.assister.core.time

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

private val deadlinePattern = Regex("""(\d{2})\.(\d{2})\.(\d{4})""")

fun parseCardDeadline(text: String): LocalDate? {
    val match = deadlinePattern.matchEntire(text.trim()) ?: return null
    val (day, month, year) = match.destructured
    return try {
        LocalDate(year.toInt(), month.toInt(), day.toInt())
    } catch (_: IllegalArgumentException) {
        null
    }
}

fun formatCardDeadline(date: LocalDate): String {
    val day = date.day.toString().padStart(2, '0')
    val month = date.month.number.toString().padStart(2, '0')
    val year = date.year.toString().padStart(4, '0')
    return "$day.$month.$year"
}

/** Дата и необязательное время дедлайна в часовом поясе аккаунта. */
data class CardDeadlineInput(val date: LocalDate, val time: kotlinx.datetime.LocalTime? = null) {
    fun toIsoString(): String = date.toString() + (time?.let { "T${it.toString().take(5)}" } ?: "")
}

fun parseCardDeadlineInput(text: String): CardDeadlineInput? {
    val match = Regex("""(\d{2}\.\d{2}\.\d{4})(?:\s+(\d{2}):(\d{2}))?""").matchEntire(text.trim()) ?: return null
    val date = parseCardDeadline(match.groupValues[1]) ?: return null
    val hour = match.groupValues[2]
    val time = if (hour.isEmpty()) null else try {
        kotlinx.datetime.LocalTime(hour.toInt(), match.groupValues[3].toInt())
    } catch (_: IllegalArgumentException) { return null }
    return CardDeadlineInput(date, time)
}

fun formatCardDeadlineInput(deadline: CardDeadlineInput): String =
    formatCardDeadline(deadline.date) + (deadline.time?.let { " ${it.toString().take(5)}" } ?: "")

fun parseIsoCardDeadline(value: String): CardDeadlineInput? = try {
    val parts = value.split('T', limit = 2)
    CardDeadlineInput(LocalDate.parse(parts[0]), parts.getOrNull(1)?.let(kotlinx.datetime.LocalTime::parse))
} catch (_: IllegalArgumentException) { null }

/** Дата без времени истекает в конце дня; заданное время сравнивается как момент в поясе аккаунта. */
fun isCardDeadlineOverdue(
    date: LocalDate,
    time: kotlinx.datetime.LocalTime?,
    now: kotlin.time.Instant,
    zone: kotlinx.datetime.TimeZone,
): Boolean {
    if (time == null) return date < now.toLocalDateTime(zone).date
    return kotlinx.datetime.LocalDateTime(date, time).toInstant(zone) < now
}
