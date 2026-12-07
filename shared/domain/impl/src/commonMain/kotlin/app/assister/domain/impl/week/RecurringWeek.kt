package app.assister.domain.impl.week

import kotlinx.datetime.LocalDate

/** Ключ появления не зависит от числа попыток обработки одной недели. */
internal fun recurringOccurrenceKey(ruleId: String, weekStart: LocalDate): String =
    "$ruleId:$weekStart"
