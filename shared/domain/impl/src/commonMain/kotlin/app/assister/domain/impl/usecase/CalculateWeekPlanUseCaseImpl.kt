package app.assister.domain.impl.usecase

import app.assister.domain.api.model.MyWeekGroup
import app.assister.domain.api.model.WeekPlan
import app.assister.domain.api.model.WeekPlanProject
import app.assister.domain.api.usecase.CalculateWeekPlanUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DefaultCalculateWeekPlanUseCase : CalculateWeekPlanUseCase {
    override fun invoke(groups: List<MyWeekGroup>, target: Int?): WeekPlan = WeekPlan(
        target = target,
        open = groups.sumOf { group -> group.cards.count { !it.isDone } },
        projects = groups.mapNotNull { group ->
            val open = group.cards.count { !it.isDone }
            open.takeIf { it > 0 }?.let { WeekPlanProject(group.projectId, group.projectName, group.projectColor, it) }
        },
    )
}
