package app.assister.domain.api.model.week

/** Итог попытки закрыть неделю. */
sealed interface CloseWeekResult {
    /** Неделя закрыта этим вызовом. */
    data class Closed(val summary: WeekClosingSummary) : CloseWeekResult

    /** Неделя была закрыта раньше; данные не изменились. */
    data object AlreadyClosed : CloseWeekResult

    /** Граница недели по часовому поясу аккаунта ещё не наступила. */
    data object BoundaryNotReached : CloseWeekResult
}
