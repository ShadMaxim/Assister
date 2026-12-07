package app.assister.domain.api.model

data class WeekPlan(
    val target: Int?,
    val open: Int,
    val projects: List<WeekPlanProject>,
)

data class WeekPlanProject(
    val projectId: ProjectId,
    val name: String,
    val color: ProjectColor,
    val open: Int,
)
