package app.assister.board.impl.mapper

import app.assister.board.api.BoardItem
import app.assister.board.api.BoardUiState
import app.assister.board.api.CardItem
import app.assister.board.api.ColumnItem
import app.assister.board.api.ProjectItem
import app.assister.board.impl.store.BoardStore
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.BoardColumn
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.WeekPeriod
import dev.zacsweers.metro.Inject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.datetime.number

/** Собирает UI-состояние доски из состояния Store. Статичные подписи живут здесь, а не в Store. */
@Inject
class BoardUiStateMapper {

    fun map(state: BoardStore.State): BoardUiState {
        val projects = state.projects ?: return BoardUiState.Loading
        return BoardUiState.Content(
            weekLabel = state.week?.let(::weekLabel) ?: "",
            projects = projects.map { project ->
                ProjectItem(
                    id = project.id.value,
                    name = project.name,
                    isSelected = project.id == state.selectedProjectId,
                )
            }.toImmutableList(),
            board = state.board?.let(::boardItem),
        )
    }

    private fun boardItem(board: Board): BoardItem {
        val currentWeek = board.columns.filter { it.kind == ColumnKind.CurrentWeek }.flatMap { it.cards }
        return BoardItem(
            projectName = board.project.name,
            progressLabel = "${currentWeek.count { it.isDone }}/${currentWeek.size}",
            columns = board.columns.map(::columnItem).toImmutableList(),
        )
    }

    private fun columnItem(column: BoardColumn): ColumnItem {
        val done = column.cards.count { it.isDone }
        val isCurrentWeek = column.kind == ColumnKind.CurrentWeek
        return ColumnItem(
            id = column.id.value,
            title = column.title,
            counter = if (isCurrentWeek) "$done/${column.cards.size}" else column.cards.size.toString(),
            progress = if (isCurrentWeek) {
                if (column.cards.isEmpty()) 0f else done.toFloat() / column.cards.size
            } else {
                null
            },
            cards = column.cards.map { CardItem(id = it.id.value, title = it.title, isDone = it.isDone) }.toImmutableList(),
        )
    }

    /** Маркер недели из дизайна: «W48 · 23–29.11» или «W49 · 30.11–06.12». */
    private fun weekLabel(week: WeekPeriod): String {
        val start = week.start
        val end = week.end
        val range = if (start.month == end.month) {
            "${start.day}–${end.day.twoDigits()}.${end.month.number.twoDigits()}"
        } else {
            "${start.day.twoDigits()}.${start.month.number.twoDigits()}–${end.day.twoDigits()}.${end.month.number.twoDigits()}"
        }
        return "W${week.number} · $range"
    }

    private fun Int.twoDigits(): String = toString().padStart(2, '0')
}
