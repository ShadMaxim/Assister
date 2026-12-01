package app.assister.core.time

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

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
