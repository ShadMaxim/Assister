package app.assister.domain.impl.week

import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.week.ClosingCard
import app.assister.domain.api.model.week.ClosingColumn
import app.assister.domain.api.model.week.ClosingProject
import app.assister.domain.api.model.week.WeekClosingInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate

class WeekClosingTest {
    private fun card(id: String, done: Boolean = false, carry: Int = 0) = ClosingCard(CardId(id), done, carry)
    private fun column(id: String, kind: ColumnKind, vararg cards: ClosingCard) = ClosingColumn(ColumnId(id), kind, cards.toList())
    private fun ids(cards: List<ClosingCard>) = cards.map { it.id.value }

    @Test
    fun consecutiveClosingsCountEachCarryAndEmptyNextWeek() {
        val first = WeekClosing.close(WeekClosingInput(LocalDate(2026, 11, 23), listOf(ClosingProject(ProjectId("p"), listOf(
            column("cur", ColumnKind.CurrentWeek, card("a"), card("b", done = true)),
            column("next", ColumnKind.NextWeek, card("n")),
        )))))
        val afterFirst = first.projects.single().columns
        assertEquals(listOf("a", "n"), ids(afterFirst[0].cards))
        assertEquals(listOf(1, 0), afterFirst[0].cards.map { it.carryCount })

        // Следующая граница применяется к результату предыдущей: оба открытых переносятся снова.
        val second = WeekClosing.close(WeekClosingInput(LocalDate(2026, 11, 30), listOf(ClosingProject(ProjectId("p"), afterFirst))))
        val current = second.projects.single().columns[0].cards
        assertEquals(listOf("a", "n"), ids(current))
        assertEquals(listOf(2, 1), current.map { it.carryCount })
        assertEquals(listOf("a"), second.summary.mostCarried.map { it.value })
        assertEquals(0, second.summary.archived)
        assertEquals(LocalDate(2026, 11, 30), second.weekStart)

        // Без изменений после переноса повторное закрытие той же недели не нужно: W03 защищает его ключом периода.
        assertEquals(first, WeekClosing.close(WeekClosingInput(LocalDate(2026, 11, 23), listOf(ClosingProject(ProjectId("p"), listOf(
            column("cur", ColumnKind.CurrentWeek, card("a"), card("b", done = true)),
            column("next", ColumnKind.NextWeek, card("n")),
        ))))), "Расчёт детерминирован")
    }

    @Test
    fun projectWithoutCurrentWeekKeepsOpenCards() {
        val result = WeekClosing.close(WeekClosingInput(LocalDate(2026, 11, 23), listOf(ClosingProject(ProjectId("p"), listOf(
            column("next", ColumnKind.NextWeek, card("n"), card("d", done = true)),
            column("later", ColumnKind.Later, card("l")),
        )))))
        val project = result.projects.single()
        assertEquals(listOf("n"), ids(project.columns[0].cards))
        assertEquals(listOf("l"), ids(project.columns[1].cards))
        assertEquals(listOf("d"), ids(project.archive))
        assertEquals(0, result.summary.raised)
    }
}
