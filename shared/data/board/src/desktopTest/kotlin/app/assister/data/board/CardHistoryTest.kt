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
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CardHistoryKind
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class CardHistoryTest {
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    private fun open(path: String) = Room.databaseBuilder<AssisterDatabase>(name = path)
        .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13)
        .setDriver(BundledSQLiteDriver()).build()

    private fun repo(db: AssisterDatabase, clock: Clock) =
        RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())

    private suspend fun RoomBoardRepository.board(id: ProjectId): Board = assertNotNull(observeBoard(id).first())
    private fun Board.card(title: String) = columns.flatMap { it.cards }.single { it.title == title }

    @Test fun collectsEventsInStableOrderAcrossRestartAndWeekClosing() = runTest {
        val dir = Files.createTempDirectory("assister-card-history")
        val path = dir.resolve("db").toString()
        try {
            val clock = MutableClock(Instant.parse("2026-11-27T10:00:00Z"))
            var db = open(path)
            var repo = repo(db, clock)
            val project = repo.createProject("Проект")
            val (current, next, _) = repo.board(project).columns.map { it.id }
            repo.addCard(current, "A"); repo.addCard(current, "B"); repo.addCard(current, "C")
            val a = repo.board(project).card("A").id
            val b = repo.board(project).card("B").id
            val c = repo.board(project).card("C").id

            clock.instant = Instant.parse("2026-11-27T11:00:00Z")
            assertTrue(repo.moveCard(a, next, null))
            clock.instant = Instant.parse("2026-11-27T11:30:00Z")
            assertTrue(repo.moveCard(a, current, null))
            clock.instant = Instant.parse("2026-11-27T12:00:00Z")
            assertTrue(repo.setCardDone(b, true))
            assertTrue(repo.addCardComment(b, "Готово"))
            clock.instant = Instant.parse("2026-11-27T13:00:00Z")
            assertTrue(repo.deleteCard(c))
            assertEquals(UndoResult.Applied, repo.undoAction(assertNotNull(repo.observeLatestUndo().first()).id))

            val board = repo.board(project)
            val historyA = board.card("A").history
            assertEquals(listOf(CardHistoryKind.Created, CardHistoryKind.Moved, CardHistoryKind.Moved), historyA.map { it.kind })
            assertEquals(listOf("Следующая неделя", "Текущая неделя"), historyA.drop(1).map { it.columnTitle })
            assertEquals(historyA.sortedBy { it.at }, historyA)
            assertTrue(historyA.none { it.isSystem })
            assertEquals(listOf(CardHistoryKind.Created, CardHistoryKind.Done), board.card("B").history.map { it.kind })
            assertEquals(listOf(CardHistoryKind.Created, CardHistoryKind.Restored), board.card("C").history.map { it.kind })

            // Перезапуск: лента читается из Room без изменений.
            db.close(); db = open(path); repo = repo(db, clock)
            assertEquals(board.card("A").history, repo.board(project).card("A").history)

            // Закрытие недели: A переносится, выполненная B уходит в архив и сохраняет прежнее выполнение.
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            assertIs<CloseWeekResult.Closed>(DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(LocalDate(2026, 11, 23)))
            val carried = repo.board(project).card("A").history.last()
            assertEquals(CardHistoryKind.Carried, carried.kind); assertTrue(carried.isSystem); assertEquals(1, carried.carryCount)
            assertEquals(1, repo.board(project).card("A").carryCount)
            val dao = db.boardDao()
            val ops = dao.operationsFor(b.value) + dao.observeProjectCardHistory(project.value).first().filter { it.entityType == EntityType.WEEK }
            val historyB = CardHistory.build(ops, emptyMap(), mapOf(b.value to 0L)).getValue(b.value)
            assertEquals(listOf(CardHistoryKind.Created, CardHistoryKind.Done, CardHistoryKind.Archived), historyB.map { it.kind })
            assertEquals(LocalDate(2026, 11, 23), historyB.last().weekStart)
            db.close()
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun prototypeCardWithoutCreateOperationGetsCreationFromCard() {
        val op = OperationEntity("o1", EntityType.CARD, "x", OperationAction.SET, "is_done", "true", 2_000, null)
        val back = OperationEntity("o2", EntityType.CARD, "x", OperationAction.SET, "archived_week_start", null, 3_000, null)
        val history = CardHistory.build(listOf(op, back), emptyMap(), mapOf("x" to 1_000L)).getValue("x")
        assertEquals(listOf(CardHistoryKind.Created, CardHistoryKind.Done, CardHistoryKind.Returned), history.map { it.kind })
        assertEquals(Instant.fromEpochMilliseconds(1_000), history.first().at)
    }

    @Test fun catchUpOfSeveralWeeksShowsFinalCarryCount() {
        val ops = listOf("3", "1", "2").mapIndexed { i, v -> OperationEntity("z$i", EntityType.CARD, "x", OperationAction.SET, "carry_count", v, 5_000, null) } +
            OperationEntity("w", EntityType.WEEK, "2026-11-23", OperationAction.CREATE, null, "2026-11-23", 5_000, null)
        val carried = CardHistory.build(ops, emptyMap(), mapOf("x" to 1_000L)).getValue("x").last()
        assertEquals(CardHistoryKind.Carried, carried.kind); assertEquals(3, carried.carryCount)
    }

}
