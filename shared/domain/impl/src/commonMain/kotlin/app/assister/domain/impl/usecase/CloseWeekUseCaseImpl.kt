package app.assister.domain.impl.usecase

import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.CloseWeekUseCase
import app.assister.domain.impl.week.AccountWeekCalendar
import app.assister.domain.impl.week.WeekClosing
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Clock
import kotlinx.datetime.LocalDate

@ContributesBinding(AppScope::class)
class DefaultCloseWeekUseCase(
    private val repository: BoardRepository,
    private val clock: Clock,
    private val timeZone: AccountTimeZoneProvider,
) : CloseWeekUseCase {
    override suspend fun invoke(weekStart: LocalDate): CloseWeekResult {
        val period = AccountWeekCalendar.periodOf(timeZone.settings(), weekStart)
        require(period.start == weekStart) { "Неделя начинается в понедельник: $weekStart" }
        if (clock.now() < period.closesAt) return CloseWeekResult.BoundaryNotReached
        return repository.closeWeek(weekStart, WeekClosing::close)
    }
}
