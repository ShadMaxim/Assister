package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.domain.api.model.CardId
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class CardStatusTest {
    @Test fun statusIsIdempotentAndJournalIsAtomic() = runTest {
        val dir = Files.createTempDirectory("assister-status")
        val path = dir.resolve("db").toString()
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = path).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            val firstTime = Instant.parse("2026-11-28T12:00:00Z")
            val nextTime = Instant.parse("2026-11-29T12:00:00Z")
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(firstTime), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(column, "Задача")
            val id = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
            assertTrue(repo.setCardDone(id, true))
            assertTrue(assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().isDone)
            val afterDone = db.boardDao().operationsFor(id.value).count { it.field == "is_done" }
            db.close()
            fun doneAt(): Long? = DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.prepareStatement("SELECT done_at FROM cards WHERE id=?").use { st ->
                st.setString(1, id.value); st.executeQuery().use { rs -> assertTrue(rs.next()); rs.getObject(1)?.let { rs.getLong(1) } }
            } }
            assertEquals(firstTime.toEpochMilliseconds(), doneAt())
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(nextTime), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertTrue(repo.setCardDone(id, true))
            assertEquals(afterDone, db.boardDao().operationsFor(id.value).count { it.field == "is_done" })
            assertFalse(repo.setCardDone(CardId("missing"), true))
            db.close(); assertEquals(firstTime.toEpochMilliseconds(), doneAt())
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(nextTime), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertTrue(repo.setCardDone(id, false))
            assertFalse(assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().isDone)
            assertEquals(setOf("true", "false"), db.boardDao().operationsFor(id.value).filter { it.field == "is_done" }.mapNotNull { it.value }.toSet())
            db.close(); assertEquals(null, doneAt())
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.createStatement().use { it.execute("CREATE TRIGGER fail_status BEFORE INSERT ON operations WHEN NEW.field = 'is_done' BEGIN SELECT RAISE(ABORT, 'journal failure'); END") } }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(nextTime), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFailsWith<Exception> { repo.setCardDone(id, true) }
            assertFalse(assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().isDone)
            db.close(); assertEquals(null, doneAt())
        } finally { dir.toFile().deleteRecursively() }
    }
}
