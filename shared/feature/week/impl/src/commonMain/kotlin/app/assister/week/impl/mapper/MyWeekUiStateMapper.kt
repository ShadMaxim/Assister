package app.assister.week.impl.mapper

import app.assister.board.api.ProjectColor
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.core.time.isCardDeadlineOverdue
import app.assister.core.time.formatWeekDates
import app.assister.domain.api.model.MyWeekGroup
import app.assister.domain.api.model.WeekPeriod
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.FridayReviewGroupItem
import app.assister.week.api.FridayReviewItem
import app.assister.week.api.MyWeekForecastItem
import app.assister.week.api.MyWeekGroupItem
import app.assister.week.api.MyWeekProjectBar
import app.assister.week.api.MyWeekStat
import app.assister.week.api.MyWeekSummaryItem
import app.assister.week.api.MyWeekPlanItem
import app.assister.week.api.MyWeekPlanProjectItem
import app.assister.week.api.MyWeekUiState
import app.assister.week.impl.store.MyWeekStore
import app.assister.domain.api.usecase.CalculateWeekPlanUseCase
import dev.zacsweers.metro.Inject
import kotlin.time.Clock
import kotlinx.collections.immutable.toImmutableList
import kotlinx.datetime.LocalDate
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

@Inject
class MyWeekUiStateMapper(private val clock: Clock, private val timeZone: AccountTimeZoneProvider, private val calculateWeekPlan: CalculateWeekPlanUseCase) {

    fun map(state: MyWeekStore.State): MyWeekUiState {
        if (state.error && state.groups.isEmpty()) return MyWeekUiState.Error
        if (state.loading) return MyWeekUiState.Loading
        val instant = clock.now()
        val now = instant.toLocalDateTime(timeZone.current())
        val today = now.date
        val period = state.week?.period
        val open = state.groups.sumOf { group -> group.cards.count { !it.isDone } }
        val done = state.groups.sumOf { it.doneCount }
        return MyWeekUiState.Content(
            header = listOfNotNull(period?.let(::weekLabel), "все проекты", "$open открыто").joinToString(" · "),
            hideCompleted = state.hideCompleted,
            groups = state.groups.map { group -> groupItem(group, state, instant) }.toImmutableList(),
            selectedCardId = state.selectedCardId?.value,
            summary = MyWeekSummaryItem(
                weekTitle = "ТЕКУЩАЯ НЕДЕЛЯ",
                dates = period?.let { longRange(it.start, it.end) } ?: "",
                stats = listOf(
                    MyWeekStat(open.toString(), "открыто"),
                    MyWeekStat(done.toString(), "выполнено"),
                    MyWeekStat(state.groups.sumOf { group -> group.cards.count { it.carryCount > 0 } }.toString(), "перенесены"),
                ).toImmutableList(),
                projects = state.groups.map { group ->
                    MyWeekProjectBar(
                        name = group.projectName,
                        color = group.projectColor.toUi(),
                        value = "${group.doneCount}/${group.cards.size}",
                        progress = if (group.cards.isEmpty()) 0f else group.doneCount.toFloat() / group.cards.size,
                    )
                }.toImmutableList(),
                forecast = state.forecast?.let(::forecastItem),
                weeklyPlan = state.weeklyTarget?.let { target ->
                    val plan = calculateWeekPlan(state.groups, target)
                    MyWeekPlanItem(target, plan.open, plan.projects.map { MyWeekPlanProjectItem(it.name, it.color.toUi(), it.open) }.toImmutableList())
                },
            ),
            filterBusy = state.filterBusy,
            overdueCount = state.groups.sumOf { group -> group.cards.count { it.overdue(instant) } },
            fridayReview = if (today.dayOfWeek == DayOfWeek.FRIDAY) {
                FridayReviewItem(state.groups.filter { it.cards.isNotEmpty() }.map { group ->
                    FridayReviewGroupItem(
                        projectId = group.projectId.value,
                        name = group.projectName,
                        color = group.projectColor.toUi(),
                        cards = group.cards.map { cardItem(it, state, instant) }.toImmutableList(),
                    )
                }.toImmutableList())
            } else null,
        )
    }

    private fun groupItem(group: MyWeekGroup, state: MyWeekStore.State, instant: kotlin.time.Instant): MyWeekGroupItem {
        val expanded = group.projectId in state.expanded
        val visible = group.cards.filter { !state.hideCompleted || !it.isDone || expanded }
        return MyWeekGroupItem(
            projectId = group.projectId.value,
            name = group.projectName,
            color = group.projectColor.toUi(),
            progress = "${group.doneCount}/${group.cards.size}",
            cards = visible.map { card -> cardItem(card, state, instant) }.toImmutableList(),
            hiddenDone = if (state.hideCompleted) group.doneCount else 0,
            expanded = expanded,
            projectExpanded = group.projectId !in state.collapsedProjects,
        )
    }

    private fun cardItem(card: app.assister.domain.api.model.MyWeekCard, state: MyWeekStore.State, instant: kotlin.time.Instant) =
        MyWeekCardItem(
            id = card.id.value,
            projectId = card.projectId.value,
            title = card.title,
            isDone = card.isDone,
            deadline = card.deadline?.let { "${it.day.twoDigits()}.${it.month.number.twoDigits()}.${it.year}" + (card.deadlineTime?.let { time -> " ${time.toString().take(5)}" } ?: "") },
            isOverdue = card.overdue(instant),
            checklistDone = card.checklistDone,
            checklistTotal = card.checklistTotal,
            commentCount = card.commentCount,
            carryCount = card.carryCount,
            statusSaving = card.id in state.savingStatuses,
            statusError = card.id in state.statusFailures,
            reviewBusy = card.id in state.reviewBusyCardIds,
            reviewKeptInPlan = card.id in state.reviewKeptCardIds,
            reviewError = card.id in state.reviewFailureCardIds,
        )

    /** Блок прогноза: граница в поясе, который её задаёт, оставшееся время и итоги расчёта закрытия. */
    private fun forecastItem(forecast: app.assister.domain.api.model.week.WeekForecast): MyWeekForecastItem {
        val period = forecast.week.period
        val zone = timeZone.settings().zoneAt(period.closesAt - kotlin.time.Duration.parse("1ms"))
        val local = period.closesAt.toLocalDateTime(zone)
        val title = "ЗАКРЫТИЕ · ${DAYS[local.dayOfWeek.ordinal]} ${local.day.twoDigits()}.${local.month.number.twoDigits()} " +
            "${local.hour.twoDigits()}:${local.minute.twoDigits()} · ${zone.id.uppercase()}"
        val remaining = forecast.week.timeUntilClose
        val lead = (if (remaining <= kotlin.time.Duration.ZERO) "Закрытие недели…" else "Через ${duration(remaining)}.") + " Если ничего не менять:"
        val currentDates = formatWeekDates(period.start, period.end)
        val nextDates = formatWeekDates(period.start.plus(kotlinx.datetime.DatePeriod(days = 7)))
        val summary = forecast.summary
        return MyWeekForecastItem(title, lead, listOf(
            "${summary.archived} ${plural(summary.archived, "выполненная", "выполненные", "выполненных")} → архив $currentDates",
            "${summary.carried} ${plural(summary.carried, "открытая", "открытые", "открытых")} → $nextDates, ↻+1",
            "${summary.raised} из «Следующей» → $nextDates",
        ).toImmutableList())
    }

    private fun app.assister.domain.api.model.MyWeekCard.overdue(instant: kotlin.time.Instant): Boolean {
        val date = deadline ?: return false
        return !isDone && isCardDeadlineOverdue(date, deadlineTime, instant, timeZone.current())
    }

    private fun duration(value: kotlin.time.Duration): String {
        val minutes = (value.inWholeMilliseconds + 59_999) / 60_000
        val days = minutes / (24 * 60)
        val hours = (minutes / 60) % 24
        return when {
            days > 0 -> "$days д $hours ч"
            hours > 0 -> "$hours ч ${minutes % 60} мин"
            else -> "$minutes мин"
        }
    }

    private fun plural(count: Int, one: String, few: String, many: String): String = when {
        count % 100 in 11..14 -> many
        count % 10 == 1 -> one
        count % 10 in 2..4 -> few
        else -> many
    }

    private fun weekLabel(week: WeekPeriod): String = formatWeekDates(week.start, week.end)

    /** «30 ноября – 6 декабря». */
    private fun longRange(start: LocalDate, end: LocalDate): String = "${start.day} ${MONTHS[start.month.number - 1]} – ${end.day} ${MONTHS[end.month.number - 1]}"

    private fun app.assister.domain.api.model.ProjectColor.toUi(): ProjectColor = ProjectColor.valueOf(name)

    private fun Int.twoDigits(): String = toString().padStart(2, '0')

    private companion object {
        val DAYS = listOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС")
        val MONTHS = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
    }
}
