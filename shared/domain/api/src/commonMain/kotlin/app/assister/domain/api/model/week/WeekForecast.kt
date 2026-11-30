package app.assister.domain.api.model.week

import app.assister.domain.api.model.CurrentWeekState

/** Прогноз закрытия текущей недели: итоги того же расчёта, что выполнит закрытие, если ничего не менять. */
data class WeekForecast(
    val week: CurrentWeekState,
    val summary: WeekClosingSummary,
)
