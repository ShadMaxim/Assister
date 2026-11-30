package app.assister.domain.impl.usecase

import app.assister.domain.api.model.week.WeekForecast
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.ObserveCurrentWeekUseCase
import app.assister.domain.api.usecase.ObserveWeekForecastUseCase
import app.assister.domain.impl.week.WeekClosing
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/** Прогноз считает тот же [WeekClosing.close], что и закрытие, по текущему снимку доски. */
@ContributesBinding(AppScope::class)
class DefaultObserveWeekForecastUseCase(
    private val repository: BoardRepository,
    private val observeCurrentWeek: ObserveCurrentWeekUseCase,
) : ObserveWeekForecastUseCase {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun invoke(): Flow<WeekForecast> {
        val week = observeCurrentWeek()
        val summary = week.map { it.period.start }.distinctUntilChanged()
            .flatMapLatest { start -> repository.observeClosingInput(start) }
            .map { input -> WeekClosing.close(input) }
        return combine(week, summary) { current, result ->
            WeekForecast(current, result.summary)
        }.distinctUntilChanged()
    }
}
