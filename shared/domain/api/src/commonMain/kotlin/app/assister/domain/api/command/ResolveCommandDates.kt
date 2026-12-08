package app.assister.domain.api.command

import kotlinx.datetime.LocalDate

/** Результат вычисления дат без изменения исходного черновика. */
data class CommandDates(
    val draft: CommandDraft.AddCard,
    val weekStart: LocalDate?,
    val deadline: DeadlineResolution,
)

sealed interface DeadlineResolution {
    data object None : DeadlineResolution
    data class Date(val value: LocalDate, val time: kotlinx.datetime.LocalTime? = null) : DeadlineResolution
    data class Ambiguous(val options: List<LocalDate>) : DeadlineResolution
    data class Invalid(val expression: String) : DeadlineResolution
}

