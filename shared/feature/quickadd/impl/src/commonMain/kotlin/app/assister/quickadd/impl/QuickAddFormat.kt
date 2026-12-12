package app.assister.quickadd.impl

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

private val weekdays = mapOf(
    DayOfWeek.MONDAY to "пн",
    DayOfWeek.TUESDAY to "вт",
    DayOfWeek.WEDNESDAY to "ср",
    DayOfWeek.THURSDAY to "чт",
    DayOfWeek.FRIDAY to "пт",
    DayOfWeek.SATURDAY to "сб",
    DayOfWeek.SUNDAY to "вс",
)

/** Дата в чипе: «пт 04.12». */
internal fun formatChipDate(date: LocalDate): String {
    val day = date.day.toString().padStart(2, '0')
    val month = date.month.number.toString().padStart(2, '0')
    return "${weekdays.getValue(date.dayOfWeek)} $day.$month"
}
