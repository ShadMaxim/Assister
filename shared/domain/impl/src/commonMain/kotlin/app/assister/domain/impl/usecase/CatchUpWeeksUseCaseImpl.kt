package app.assister.domain.impl.usecase

import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.CatchUpWeeksUseCase
import app.assister.domain.api.usecase.CloseWeekUseCase
import app.assister.domain.impl.week.AccountWeekCalendar
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus

@ContributesBinding(AppScope::class)
class DefaultCatchUpWeeksUseCase(
    private val repository: BoardRepository,
    private val closeWeek: CloseWeekUseCase,
    private val clock: Clock,
    private val timeZone: AccountTimeZoneProvider,
) : CatchUpWeeksUseCase {
    override suspend fun invoke(): List<CloseWeekResult.Closed> {
        val current = AccountWeekCalendar.periodAt(timeZone.settings(), clock.now()).start
        // Импорт старого архива не должен запускать перенос за недели до начала учёта.
        val next = repository.lastClosedWeek()?.plus(WEEK)
        val start = repository.weekTrackingStart(next ?: current)
        var week = maxOf(next ?: start, start)
        val closed = mutableListOf<CloseWeekResult.Closed>()
        // Каждая неделя — своя транзакция: прерванный догон продолжится с первой незакрытой.
        while (week < current) {
            val result = closeWeek(week)
            if (result is CloseWeekResult.Closed) closed += result
            if (result == CloseWeekResult.BoundaryNotReached) break
            week = week.plus(WEEK)
        }
        repository.materializeRecurringCards(current)
        return closed
    }

    private companion object {
        val WEEK = DatePeriod(days = 7)
    }
}
