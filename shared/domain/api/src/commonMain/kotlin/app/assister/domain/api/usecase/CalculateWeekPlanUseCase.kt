package app.assister.domain.api.usecase

import app.assister.domain.api.model.MyWeekGroup
import app.assister.domain.api.model.WeekPlan

fun interface CalculateWeekPlanUseCase {
    operator fun invoke(groups: List<MyWeekGroup>, target: Int?): WeekPlan
}
