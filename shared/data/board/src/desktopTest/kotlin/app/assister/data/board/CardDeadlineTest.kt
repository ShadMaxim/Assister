package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.domain.api.model.CardId
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import java.sql.DriverManager
import app.assister.core.database.AssisterMigrations
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.InboxDeadlineChange

class CardDeadlineTest {
    @Test fun deadlineSurvivesMoveAndReopenAndCanBeCleared() = runTest {
        val dir = Files.createTempDirectory("assister-deadline")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = dir.resolve("db").toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val columns = assertNotNull(repo.observeBoard(project).first()).columns
            repo.addCard(columns[0].id, "Задача")
            val card = assertNotNull(repo.observeBoard(project).first()).columns[0].cards.single().id
            val date = LocalDate(2026, 12, 7)
            assertTrue(repo.setCardDeadline(card, date))
            assertTrue(repo.setCardDeadline(card, date))
            assertEquals(1, db.boardDao().operationsFor(card.value).count { it.field == "deadline" })
            assertTrue(repo.moveCard(card, columns[1].id, null))
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertEquals(date, assertNotNull(repo.observeBoard(project).first()).columns[1].cards.single().deadline)
            assertTrue(repo.setCardDeadline(card, null))
            assertNull(assertNotNull(repo.observeBoard(project).first()).columns[1].cards.single().deadline)
            assertEquals(listOf("2026-12-07", null), db.boardDao().operationsFor(card.value).filter { it.field == "deadline" }.map { it.value }.sortedBy { it == null })
            assertFalse(repo.setCardDeadline(CardId("missing"), date))
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
    @Test fun migratedDatesAndNewTimesSurviveEditingMoveAndRestart() = runTest {
        val dir = Files.createTempDirectory("assister-deadline-migration")
        val file = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = file)
            .addMigrations(*AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
        fun repo(db: AssisterDatabase) = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
        try {
            var db = open()
            var repository = repo(db)
            val project = repository.createProject("Проект")
            val columns = assertNotNull(repository.observeBoard(project).first()).columns
            repository.addCard(columns[0].id, "Старая дата")
            val id = assertNotNull(repository.observeBoard(project).first()).columns[0].cards.single().id
            val date = LocalDate(2026, 12, 7)
            assertTrue(repository.setCardDeadline(id, date))
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("ALTER TABLE cards DROP COLUMN deadline_time")
                    sql.execute("DROP TABLE IF EXISTS sync_queue")
                    sql.execute("PRAGMA user_version = 14")
                }
            }
            db = open(); repository = repo(db)
            val migrated = assertNotNull(repository.observeBoard(project).first()).columns[0].cards.single()
            assertEquals(date, migrated.deadline)
            assertNull(migrated.deadlineTime)
            val time = LocalTime(14, 30)
            assertTrue(repository.setCardDeadlineWithTime(id, date, time))
            assertTrue(repository.moveCard(id, columns[1].id, null))
            db.close(); db = open(); repository = repo(db)
            val saved = assertNotNull(repository.observeBoard(project).first()).columns[1].cards.single()
            assertEquals(date, saved.deadline)
            assertEquals(time, saved.deadlineTime)
            assertTrue(repository.setCardDeadline(id, LocalDate(2026, 12, 8)))
            assertEquals(time, assertNotNull(repository.observeBoard(project).first()).columns[1].cards.single().deadlineTime)
            assertTrue(repository.setCardDeadlineWithTime(id, date, null))
            assertNull(assertNotNull(repository.observeBoard(project).first()).columns[1].cards.single().deadlineTime)
            assertTrue(repository.setCardDeadlineWithTime(id, date, time))
            assertTrue(repository.setCardDeadline(id, null))
            val cleared = assertNotNull(repository.observeBoard(project).first()).columns[1].cards.single()
            assertNull(cleared.deadline); assertNull(cleared.deadlineTime)
            val operations = db.boardDao().operationsFor(id.value)
            assertTrue(operations.any { it.field == "deadline_time" && it.value == "14:30" })
            assertTrue(operations.any { it.field == "deadline_time" && it.value == null })
            val created = assertNotNull(repository.addCommandCardWithTime(columns[1].id, "Быстро добавить", date, time, CardSource.Manual))
            assertEquals(time, assertNotNull(repository.observeBoard(project).first()).columns[1].cards.first { it.id == created.id }.deadlineTime)
            val quickInbox = assertNotNull(repository.addCommandInboxCardWithTime("Быстро во входящие", date, time, CardSource.Manual))
            assertEquals(time, repository.observeInbox().first().first { it.id == quickInbox.id }.deadlineTime)
            val inbox = assertNotNull(repository.addInboxCard("Входящая", CardSource.Manual))
            assertNotNull(repository.moveInboxCard(inbox, project, columns[0].id, InboxDeadlineChange.Set(date, time)))
            assertEquals(time, assertNotNull(repository.observeBoard(project).first()).columns[0].cards.single().deadlineTime)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

}
