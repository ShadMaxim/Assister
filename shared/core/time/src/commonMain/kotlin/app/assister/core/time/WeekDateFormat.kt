package app.assister.core.time

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** Понятный диапазон календарной недели; год добавляется, если он нужен для различения архивов. */
fun formatWeekDates(start: LocalDate, end: LocalDate = start.plus(DatePeriod(days = 6)), includeYear: Boolean = false): String {
    val months = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    val first = "${start.day} ${months[start.month.number - 1]}"
    val last = "${end.day} ${months[end.month.number - 1]}"
    return when {
        start.year != end.year -> "$first ${start.year} — $last ${end.year}"
        includeYear -> "$first — $last ${end.year}"
        else -> "$first — $last"
    }
}
