package app.assister.domain.impl.usecase

import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.usecase.ObserveCurrentWeekUseCase
import kotlin.time.Clock
import kotlin.time.Duration
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import app.assister.domain.api.usecase.DismissWeekSummaryUseCase
import app.assister.domain.api.usecase.GetCurrentWeekUseCase
import app.assister.domain.api.usecase.ObserveBoardWeekUseCase
import app.assister.domain.api.usecase.ObservePendingWeekSummaryUseCase
import app.assister.domain.impl.week.AccountWeekCalendar
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

@ContributesBinding(AppScope::class)
class DefaultObserveCurrentWeekUseCase(
    private val repository: BoardRepository,
    private val currentWeek: GetCurrentWeekUseCase,
    private val timeZone: AccountTimeZoneProvider,
    private val clock: Clock,
) : ObserveCurrentWeekUseCase {
    override fun invoke() = combine(
        flow = repository.observeActiveWeekStart(),
        flow2 = flow {
            while (currentCoroutineContext().isActive) {
                emit(clock.now())
                delay(1_000)
            }
        },
        transform = { start, now ->
            val period = start?.let { AccountWeekCalendar.periodOf(timeZone.settings(), it) } ?: currentWeek()
            CurrentWeekState(period, (period.closesAt - now).coerceAtLeast(Duration.ZERO))
        },
    ).distinctUntilChanged()
}

@ContributesBinding(AppScope::class)
class DefaultObserveBoardWeekUseCase(
    private val observeCurrentWeek: ObserveCurrentWeekUseCase,
) : ObserveBoardWeekUseCase {
    override fun invoke() = observeCurrentWeek().map { it.period }.distinctUntilChanged()
}

@ContributesBinding(AppScope::class)
class DefaultObservePendingWeekSummaryUseCase(private val repository: BoardRepository) : ObservePendingWeekSummaryUseCase {
    override fun invoke() = repository.observePendingWeekSummary().distinctUntilChanged()
}

@ContributesBinding(AppScope::class)
class DefaultDismissWeekSummaryUseCase(private val repository: BoardRepository) : DismissWeekSummaryUseCase {
    override suspend fun invoke(weekStart: LocalDate) = repository.dismissWeekSummary(weekStart)
}
