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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class CardDeletionTest {
    @Test fun deleteIsIdempotentAndPreservesRelatedData() = runTest {
        val dir = Files.createTempDirectory("assister-card-deletion")
        val path = dir.resolve("db").toString()
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = path).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(column, "Удаляемая"); repo.addCard(column, "Остаётся")
            var cards = assertNotNull(repo.observeBoard(project).first()).columns.first().cards
            val deleted = cards.first().id; val kept = cards.last().id
            assertTrue(repo.addChecklistItem(deleted, "Пункт")); assertTrue(repo.addCardComment(deleted, "Комментарий"))
            assertTrue(repo.createAndAssignLabel(deleted, "Метка")); assertTrue(repo.addCardLink(deleted, "Ссылка", "https://example.com"))
            assertTrue(repo.setCardDone(deleted, true))
            assertTrue(repo.deleteCard(deleted)); assertTrue(repo.deleteCard(deleted))
            assertFalse(repo.deleteCard(CardId("missing")))
            cards = assertNotNull(repo.observeBoard(project).first()).columns.first().cards
            assertEquals(listOf(kept), cards.map { it.id })
            assertEquals(1, db.boardDao().operationsFor(deleted.value).count { it.action == "delete" })
            assertFalse(repo.setCardDone(deleted, false))
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.prepareStatement("SELECT title, description, is_done, done_at, deleted_at FROM cards WHERE id=?").use { st ->
                st.setString(1, deleted.value); st.executeQuery().use { rs ->
                    assertTrue(rs.next()); assertEquals("Удаляемая", rs.getString(1)); assertEquals(1, rs.getInt(3)); assertNotNull(rs.getObject(4)); assertNotNull(rs.getObject(5))
                }
                listOf("checklist_items", "card_comments", "card_links", "card_labels").forEach { table -> conn.prepareStatement("SELECT COUNT(*) FROM $table WHERE card_id=? AND deleted_at IS NULL").use { q -> q.setString(1, deleted.value); q.executeQuery().use { rs -> assertTrue(rs.next()); assertEquals(1, rs.getInt(1)) } } }
            } }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertEquals(listOf(kept), assertNotNull(repo.observeBoard(project).first()).columns.first().cards.map { it.id })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.createStatement().use { sql ->
                sql.execute("CREATE TRIGGER fail_card_delete BEFORE INSERT ON operations WHEN NEW.entity_type = 'card' AND NEW.action = 'delete' BEGIN SELECT RAISE(ABORT, 'journal failure'); END")
            } }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFailsWith<Exception> { repo.deleteCard(kept) }
            assertEquals(listOf(kept), assertNotNull(repo.observeBoard(project).first()).columns.first().cards.map { it.id })
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun archivedWeekAndArchivedProjectCardCanBeDeleted() = runTest {
        val dir = Files.createTempDirectory("assister-archive-card-delete")
        val path = dir.resolve("db").toString()
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = path).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(column, "Архив недели"); repo.addCard(column, "Архив проекта")
            val cards = assertNotNull(repo.observeBoard(project).first()).columns.first().cards
            val week = cards.first().id; val archivedProject = cards.last().id
            repo.archiveProject(project); db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.prepareStatement("UPDATE cards SET archived_week_start='2026-11-16' WHERE id=?").use { st -> st.setString(1, week.value); st.executeUpdate() } }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertTrue(repo.deleteCard(week)); assertTrue(repo.deleteCard(archivedProject)); assertTrue(repo.deleteCard(week))
            assertEquals(1, db.boardDao().operationsFor(week.value).count { it.action == "delete" })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.prepareStatement("SELECT COUNT(*) FROM cards WHERE id IN (?, ?) AND deleted_at IS NOT NULL").use { st ->
                st.setString(1, week.value); st.setString(2, archivedProject.value); st.executeQuery().use { rs -> assertTrue(rs.next()); assertEquals(2, rs.getInt(1)) }
            } }
        } finally { dir.toFile().deleteRecursively() }
    }
}
