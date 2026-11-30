package app.assister.week.impl.mapper

import app.assister.board.api.ProjectColor
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.MyWeekGroup
import app.assister.domain.api.model.WeekPeriod
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.MyWeekGroupItem
import app.assister.week.api.MyWeekProjectBar
import app.assister.week.api.MyWeekStat
import app.assister.week.api.MyWeekSummaryItem
import app.assister.week.api.MyWeekUiState
import app.assister.week.impl.store.MyWeekStore
import dev.zacsweers.metro.Inject
import kotlin.time.Clock
import kotlinx.collections.immutable.toImmutableList
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

@Inject
class MyWeekUiStateMapper(private val clock: Clock, private val timeZone: AccountTimeZoneProvider) {

    fun map(state: MyWeekStore.State): MyWeekUiState {
        if (state.error && state.groups.isEmpty()) return MyWeekUiState.Error
        if (state.loading) return MyWeekUiState.Loading
        val today = clock.now().toLocalDateTime(timeZone.current()).date
        val period = state.week?.period
        val open = state.groups.sumOf { group -> group.cards.count { !it.isDone } }
        val done = state.groups.sumOf { it.doneCount }
        return MyWeekUiState.Content(
            header = listOfNotNull(period?.let(::weekLabel), "все проекты", "$open открыто").joinToString(" · "),
            hideCompleted = state.hideCompleted,
            groups = state.groups.map { group -> groupItem(group, state, today) }.toImmutableList(),
            selectedCardId = state.selectedCardId?.value,
            summary = MyWeekSummaryItem(
                weekTitle = period?.let { "НЕДЕЛЯ ${it.number}" } ?: "НЕДЕЛЯ",
                dates = period?.let { longRange(it.start, it.end) } ?: "",
                stats = listOf(
                    MyWeekStat(open.toString(), "открыто"),
                    MyWeekStat(done.toString(), "выполнено"),
                    MyWeekStat(state.groups.sumOf { group -> group.cards.count { it.carryCount > 0 } }.toString(), "перенесены"),
                ).toImmutableList(),
                projects = state.groups.map { group ->
                    MyWeekProjectBar(group.projectName, group.projectColor.toUi(), "${group.doneCount}/${group.cards.size}",
                        if (group.cards.isEmpty()) 0f else group.doneCount.toFloat() / group.cards.size)
                }.toImmutableList(),
            ),
            filterBusy = state.filterBusy,
        )
    }

    private fun groupItem(group: MyWeekGroup, state: MyWeekStore.State, today: LocalDate): MyWeekGroupItem {
        val expanded = group.projectId in state.expanded
        val visible = group.cards.filter { !state.hideCompleted || !it.isDone || expanded }
        return MyWeekGroupItem(
            projectId = group.projectId.value,
            name = group.projectName,
            color = group.projectColor.toUi(),
            progress = "${group.doneCount}/${group.cards.size}",
            cards = visible.map { card ->
                MyWeekCardItem(
                    id = card.id.value,
                    projectId = card.projectId.value,
                    title = card.title,
                    isDone = card.isDone,
                    deadline = card.deadline?.let { "${it.day.twoDigits()}.${it.month.number.twoDigits()}.${it.year}" },
                    isOverdue = card.deadline?.let { it < today && !card.isDone } == true,
                    checklistDone = card.checklistDone,
                    checklistTotal = card.checklistTotal,
                    commentCount = card.commentCount,
                    carryCount = card.carryCount,
                    statusSaving = card.id in state.savingStatuses,
                    statusError = card.id in state.statusFailures,
                )
            }.toImmutableList(),
            hiddenDone = if (state.hideCompleted) group.doneCount else 0,
            expanded = expanded,
        )
    }

    /** «W49 · 30.11–06.12», как на доске. */
    private fun weekLabel(week: WeekPeriod): String {
        val start = week.start
        val end = week.end
        val range = if (start.month == end.month) "${start.day}–${end.day.twoDigits()}.${end.month.number.twoDigits()}"
        else "${start.day.twoDigits()}.${start.month.number.twoDigits()}–${end.day.twoDigits()}.${end.month.number.twoDigits()}"
        return "W${week.number} · $range"
    }

    /** «30 ноября – 6 декабря». */
    private fun longRange(start: LocalDate, end: LocalDate): String = "${start.day} ${MONTHS[start.month.number - 1]} – ${end.day} ${MONTHS[end.month.number - 1]}"

    private fun app.assister.domain.api.model.ProjectColor.toUi(): ProjectColor = ProjectColor.valueOf(name)

    private fun Int.twoDigits(): String = toString().padStart(2, '0')

    private companion object {
        val MONTHS = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
    }
}
