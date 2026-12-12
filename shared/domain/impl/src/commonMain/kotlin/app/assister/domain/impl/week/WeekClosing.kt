package app.assister.domain.impl.week

import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.week.ClosedProject
import app.assister.domain.api.model.week.ClosingCard
import app.assister.domain.api.model.week.ClosingProject
import app.assister.domain.api.model.week.ProjectClosingSummary
import app.assister.domain.api.model.week.WeekClosingInput
import app.assister.domain.api.model.week.WeekClosingResult
import app.assister.domain.api.model.week.WeekClosingSummary

/**
 * Правила закрытия недели из таблицы PRODUCT_SPEC.md. Чистая функция «до → после»:
 * те же правила реализует сервер и проверяет общими примерами `testdata/week-closing`.
 * Удалённые карточки не переносятся и не архивируются: они остаются в своей колонке после активных.
 */
object WeekClosing {

    fun close(input: WeekClosingInput): WeekClosingResult {
        val projects = input.projects.map(::closeProject)
        val inboxArchive = input.inbox.filter { !it.isDeleted && it.isDone }
        val summaries = projects.map { it.summary }
        val carried = projects.flatMap { it.carried }
        val maxCarry = carried.maxOfOrNull { it.carryCount }
        return WeekClosingResult(
            weekStart = input.weekStart,
            projects = projects.map { it.project },
            inbox = input.inbox.filter { it.isDeleted || !it.isDone },
            inboxArchive = inboxArchive,
            summary = WeekClosingSummary(
                archived = summaries.sumOf { it.archived } + inboxArchive.size,
                carried = summaries.sumOf { it.carried },
                raised = summaries.sumOf { it.raised },
                inboxArchived = inboxArchive.size,
                byProject = summaries,
                mostCarried = carried.filter { it.carryCount == maxCarry }.map { it.id },
            ),
        )
    }

    private class ProjectClosing(val project: ClosedProject, val carried: List<ClosingCard>, val summary: ProjectClosingSummary)

    private fun closeProject(project: ClosingProject): ProjectClosing {
        fun open(kind: ColumnKind) = project.columns.filter { it.kind == kind }.flatMap { column -> column.cards.filter { !it.isDeleted && !it.isDone } }
        val archive = project.columns.flatMap { column -> column.cards.filter { !it.isDeleted && it.isDone } }
        // Без «Текущей недели» переносить некуда: открытые карточки остаются на месте.
        val targetId = project.columns.firstOrNull { it.kind == ColumnKind.CurrentWeek }?.id
        val carried = if (targetId == null) emptyList() else open(ColumnKind.CurrentWeek).map { it.copy(carryCount = it.carryCount + 1) }
        val raised = if (targetId == null) emptyList() else open(ColumnKind.NextWeek)
        val columns = project.columns.map { column ->
            val staying = column.cards.filter { !it.isDeleted && !it.isDone }
            val active = when (column.kind) {
                ColumnKind.CurrentWeek -> if (column.id == targetId) carried + raised else emptyList()
                ColumnKind.NextWeek -> if (targetId != null) emptyList() else staying
                ColumnKind.Later, ColumnKind.Custom -> staying
            }
            // В каждой колонке сначала активные карточки по правилам, затем удалённые в прежнем порядке.
            column.copy(cards = active + column.cards.filter { it.isDeleted })
        }
        return ProjectClosing(
            project = ClosedProject(project.id, columns, archive),
            carried = carried,
            summary = ProjectClosingSummary(project.id, archive.size, carried.size, raised.size),
        )
    }
}
