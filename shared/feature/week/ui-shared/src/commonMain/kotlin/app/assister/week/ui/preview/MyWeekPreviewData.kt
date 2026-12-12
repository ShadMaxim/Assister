package app.assister.week.ui.preview

import app.assister.board.api.ProjectColor
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.MyWeekComponent
import app.assister.week.api.MyWeekForecastItem
import app.assister.week.api.MyWeekGroupItem
import app.assister.week.api.MyWeekIntent
import app.assister.week.api.MyWeekProjectBar
import app.assister.week.api.MyWeekStat
import app.assister.week.api.MyWeekSummaryItem
import app.assister.week.api.MyWeekPlanItem
import app.assister.week.api.MyWeekPlanProjectItem
import app.assister.week.api.MyWeekUiState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import app.assister.week.api.FridayReviewGroupItem
import app.assister.week.api.FridayReviewItem

val previewWeekCard = MyWeekCardItem(
    id = "release",
    projectId = "android",
    title = "Подготовить релиз Compose",
    isDone = false,
    deadline = "04.12.2026",
    checklistDone = 2,
    checklistTotal = 3,
    commentCount = 1,
)

val previewWeekGroup = MyWeekGroupItem(
    projectId = "android",
    name = "Android",
    color = ProjectColor.Green,
    progress = "1/2",
    cards = persistentListOf(previewWeekCard),
    hiddenDone = 1,
)

val previewWeekSummary = MyWeekSummaryItem(
    weekTitle = "ТЕКУЩАЯ НЕДЕЛЯ",
    dates = "30 ноября – 6 декабря",
    stats = persistentListOf(MyWeekStat("2", "всего"), MyWeekStat("1", "выполнена")),
    projects = persistentListOf(MyWeekProjectBar("Android", ProjectColor.Green, "1/2", .5f)),
    forecast = MyWeekForecastItem("ЗАКРЫТИЕ · ПН 07.12 00:00", "Через 4 дня", persistentListOf("1 задача уйдёт в архив", "1 задача будет перенесена")),
    weeklyPlan = MyWeekPlanItem(5, 1, persistentListOf(MyWeekPlanProjectItem("Android", ProjectColor.Green, 1))),
)

val previewMyWeek = MyWeekUiState.Content(
    header = "30 ноя — 6 дек · все проекты · 1 открыта",
    hideCompleted = true,
    groups = persistentListOf(previewWeekGroup),
    selectedCardId = previewWeekCard.id,
    summary = previewWeekSummary,
)

fun previewMyWeekComponent(state: MyWeekUiState) = object : MyWeekComponent {
    override val uiState = MutableStateFlow(state)
    override fun onIntent(intent: MyWeekIntent) = Unit
}

val previewCarriedWeekCard = MyWeekCardItem(
    id = "migration", projectId = "android", title = "Перенести настройки в Room", isDone = false, carryCount = 3,
)

val previewFridayReviewGroup = FridayReviewGroupItem(
    projectId = "android",
    name = "Android",
    color = ProjectColor.Green,
    cards = persistentListOf(previewWeekCard.copy(id = "tests", title = "Прогнать UI-тесты", isDone = true), previewWeekCard.copy(carryCount = 1), previewCarriedWeekCard),
)

val previewFridayReview = FridayReviewItem(persistentListOf(previewFridayReviewGroup))
