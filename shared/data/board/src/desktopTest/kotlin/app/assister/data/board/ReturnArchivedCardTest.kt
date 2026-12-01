package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.Migration10To11
import app.assister.core.database.Migration11To12
import app.assister.core.database.Migration12To13
import app.assister.core.database.Migration1To2
import app.assister.core.database.Migration2To3
import app.assister.core.database.Migration3To4
import app.assister.core.database.Migration4To5
import app.assister.core.database.Migration5To6
import app.assister.core.database.Migration6To7
import app.assister.core.database.Migration7To8
import app.assister.core.database.Migration8To9
import app.assister.core.database.Migration9To10
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CardHistoryKind
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.model.week.ReturnArchivedCardResult
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class ReturnArchivedCardTest {
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    private fun open(path: String) = Room.databaseBuilder<AssisterDatabase>(name = path)
        .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13)
        .setDriver(BundledSQLiteDriver()).build()

    private fun repo(db: AssisterDatabase, clock: Clock) =
        RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())

    private suspend fun RoomBoardRepository.board(id: ProjectId): Board = assertNotNull(observeBoard(id).first())

    @Test fun returnsOpenCardToCurrentWeekKeepingDataAndHistory() = runTest {
        val dir = Files.createTempDirectory("assister-return-card")
        val path = dir.resolve("db").toString()
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            var db = open(path)
            var repo = repo(db, clock)
            val project = repo.createProject("Проект")
            val current = repo.board(project).columns[0].id
            repo.addCard(current, "Готово"); repo.addCard(current, "Вторая")
            val cards = repo.board(project).columns[0].cards
            val done = cards.first { it.title == "Готово" }.id
            val other = cards.first { it.title == "Вторая" }.id
            assertTrue(repo.setCardDeadline(done, LocalDate(2026, 12, 4)))
            assertTrue(repo.addChecklistItem(done, "Пункт"))
            assertTrue(repo.addCardComment(done, "Комментарий"))
            assertTrue(repo.addCardLink(done, "Сайт", "https://example.com"))
            assertTrue(repo.setCardDone(done, true)); assertTrue(repo.setCardDone(other, true))

            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            val week = LocalDate(2026, 11, 23)
            assertIs<CloseWeekResult.Closed>(DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(week))
            repo.addCard(repo.board(project).columns[0].id, "Новая")
            val summary = repo.observeArchivedWeeks(project).first().single()

            clock.instant = Instant.parse("2026-11-30T09:00:00Z")
            assertEquals(ReturnArchivedCardResult.Returned, repo.returnArchivedCard(done))
            val operations = db.boardDao().operationsFor(done.value).size
            assertEquals(ReturnArchivedCardResult.AlreadyReturned, repo.returnArchivedCard(done))
            assertEquals(operations, db.boardDao().operationsFor(done.value).size)
            assertEquals(listOf(other), repo.observeArchivedWeekCards(project, week).first().map { it.id })
            assertEquals(summary, repo.observeArchivedWeeks(project).first().single())

            db.close(); db = open(path); repo = repo(db, clock)
            val column = repo.board(project).columns[0]
            assertEquals(listOf("Новая", "Готово"), column.cards.map { it.title })
            val returned = column.cards.last()
            assertEquals(done, returned.id); assertFalse(returned.isDone)
            assertEquals(LocalDate(2026, 12, 4), returned.deadline)
            assertEquals("Пункт", returned.checklist.single().title)
            assertEquals("Комментарий", returned.comments.single().text)
            assertEquals(1, returned.links.size)
            assertEquals(listOf(CardHistoryKind.Created, CardHistoryKind.Done, CardHistoryKind.Archived, CardHistoryKind.Returned),
                returned.history.map { it.kind })

            // Последняя карточка недели возвращается — пустая неделя исчезает из архива.
            assertEquals(ReturnArchivedCardResult.Returned, repo.returnArchivedCard(other))
            assertEquals(emptyList(), repo.observeArchivedWeeks(project).first())
            db.close()
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun refusesArchivedProjectAndDeletedOrUnknownCard() = runTest {
        val dir = Files.createTempDirectory("assister-return-card-refuse")
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            val db = open(dir.resolve("db").toString())
            val repo = repo(db, clock)
            val project = repo.createProject("Проект")
            val current = repo.board(project).columns[0].id
            repo.addCard(current, "A")
            val card = repo.board(project).columns[0].cards.single().id
            assertTrue(repo.setCardDone(card, true))
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            assertIs<CloseWeekResult.Closed>(DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(LocalDate(2026, 11, 23)))

            repo.archiveProject(project)
            val operations = db.boardDao().operationsFor(card.value).size
            assertEquals(ReturnArchivedCardResult.ProjectArchived, repo.returnArchivedCard(card))
            assertEquals(operations, db.boardDao().operationsFor(card.value).size)
            assertEquals(1, repo.observeArchivedWeekCards(project, LocalDate(2026, 11, 23)).first().size)
            assertEquals(ReturnArchivedCardResult.Unavailable, repo.returnArchivedCard(CardId("missing")))
            db.close()
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
