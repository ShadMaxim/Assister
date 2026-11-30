package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import app.assister.domain.impl.usecase.DefaultObserveWeekForecastUseCase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class WeekForecastTest {
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    private suspend fun RoomBoardRepository.board(id: ProjectId): Board = assertNotNull(observeBoard(id).first())

    @Test fun forecastMatchesActualClosingAndFollowsBoardChanges() = runTest {
        val dir = Files.createTempDirectory("assister-forecast")
        val db = Room.databaseBuilder<AssisterDatabase>(name = dir.resolve("db").toString()).setDriver(BundledSQLiteDriver()).build()
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            val repo = RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val week = CurrentWeekState(WeekPeriod(48, LocalDate(2026, 11, 23), LocalDate(2026, 11, 29), Instant.parse("2026-11-30T00:00:00Z")), 3.days)
            val forecast = DefaultObserveWeekForecastUseCase(repo) { flowOf(week) }
            suspend fun summary() = forecast().first().summary

            // Пустая база — нули.
            assertEquals(Triple(0, 0, 0), summary().let { Triple(it.archived, it.carried, it.raised) })

            val project = repo.createProject("Проект")
            val (current, next, later) = repo.board(project).columns.map { it.id }
            listOf("A", "B", "C").forEach { repo.addCard(current, it) }
            listOf("N1", "N2").forEach { repo.addCard(next, it) }
            repo.addCard(later, "L")
            val archived = repo.createProject("Архивный")
            repo.addCard(repo.board(archived).columns[0].id, "X")
            val cards = repo.board(project).columns.flatMap { it.cards }.associateBy { it.title }
            assertTrue(repo.setCardDone(cards.getValue("A").id, true))
            assertTrue(repo.setCardDone(cards.getValue("L").id, true))
            repo.archiveProject(archived)
            // Выполнение, перемещение и удаление пересчитывают прогноз.
            assertEquals(Triple(2, 3, 2), summary().let { Triple(it.archived, it.carried, it.raised) })
            assertTrue(repo.moveCard(cards.getValue("N2").id, current, null))
            assertTrue(repo.deleteCard(cards.getValue("C").id))
            val expected = summary()
            assertEquals(Triple(2, 3, 1), expected.let { Triple(it.archived, it.carried, it.raised) })

            // Фактическое закрытие того же состояния даёт те же итоги, включая архивный проект.
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            val actual = assertIs<CloseWeekResult.Closed>(DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(LocalDate(2026, 11, 23))).summary
            assertEquals(expected, actual)
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }
}
