package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.OperationAction
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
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

class CardMoveTest {
    @Test fun moveAcrossAndWithinColumnsPreservesDataAndSurvivesReopen() = runTest {
        val directory = Files.createTempDirectory("assister-move-card")
        val file = directory.resolve("room.db")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val original = assertNotNull(repo.observeBoard(project).first())
            val first = original.columns[0].id
            val second = original.columns[1].id
            val empty = original.columns[2].id
            listOf("A", "B", "C").forEach { repo.addCard(first, it) }
            listOf("D", "Архив", "E").forEach { repo.addCard(second, it) }
            var board = assertNotNull(repo.observeBoard(project).first())
            val cards = board.columns[0].cards.associateBy { it.title }
            val target = board.columns[1].cards.associateBy { it.title }
            val a = cards.getValue("A").id
            val b = cards.getValue("B").id
            val c = cards.getValue("C").id
            val d = target.getValue("D").id
            val e = target.getValue("E").id
            val archived = target.getValue("Архив").id
            repo.setCardDone(b, true)
            val history = db.boardDao().operationsFor(b.value)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.prepareStatement("UPDATE cards SET deadline='2026-12-07', description='описание', carry_count=3 WHERE id=?").use { st -> st.setString(1, b.value); st.executeUpdate() }
                connection.prepareStatement("UPDATE cards SET archived_week_start='2026-11-16' WHERE id=?").use { st -> st.setString(1, archived.value); st.executeUpdate() }
            }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFalse(repo.moveCard(archived, second, null))
            assertFalse(repo.moveCard(a, second, archived))
            // Перестановка в начало, середину и конец с учётом неизменённых карточек.
            assertTrue(repo.moveCard(c, first, a))
            assertEquals(listOf("C", "A", "B"), assertNotNull(repo.observeBoard(project).first()).columns[0].cards.map { it.title })
            assertTrue(repo.moveCard(c, first, b))
            assertEquals(listOf("A", "C", "B"), assertNotNull(repo.observeBoard(project).first()).columns[0].cards.map { it.title })
            assertTrue(repo.moveCard(c, first, null))
            assertEquals(listOf("A", "B", "C"), assertNotNull(repo.observeBoard(project).first()).columns[0].cards.map { it.title })
            val noOpCount = db.boardDao().operationsFor(c.value).size
            assertTrue(repo.moveCard(c, first, null))
            assertTrue(repo.moveCard(c, first, c))
            val bCount = db.boardDao().operationsFor(b.value).size
            assertTrue(repo.moveCard(b, first, c))
            assertEquals(bCount, db.boardDao().operationsFor(b.value).size)
            assertEquals(noOpCount, db.boardDao().operationsFor(c.value).size)
            assertTrue(repo.moveCard(b, second, e))
            board = assertNotNull(repo.observeBoard(project).first())
            assertEquals(listOf("D", "B", "E"), board.columns[1].cards.map { it.title })
            assertEquals(b, board.columns[1].cards[1].id)
            val movedCount = db.boardDao().operationsFor(b.value).size
            assertTrue(repo.moveCard(b, second, e))
            assertEquals(movedCount, db.boardDao().operationsFor(b.value).size)
            assertTrue(board.columns[1].cards[1].isDone)
            assertTrue(repo.moveCard(a, empty, null))
            assertEquals(listOf("A"), assertNotNull(repo.observeBoard(project).first()).columns[2].cards.map { it.title })
            val bOps = db.boardDao().operationsFor(b.value)
            assertTrue(history.all { it in bOps })
            assertEquals(second.value, bOps.single { it.field == "column_id" }.value)
            assertEquals(1, bOps.count { it.field == "sort_key" })
            val expected = assertNotNull(repo.observeBoard(project).first()).columns.map { it.cards.map { card -> card.id } }
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertEquals(expected, assertNotNull(repo.observeBoard(project).first()).columns.map { it.cards.map { card -> card.id } })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.prepareStatement("SELECT column_id,deadline,description,carry_count,is_done,done_at FROM cards WHERE id=?").use { st ->
                    st.setString(1, b.value); st.executeQuery().use { rs ->
                        assertTrue(rs.next()); assertEquals(second.value, rs.getString(1)); assertEquals("2026-12-07", rs.getString(2))
                        assertEquals("описание", rs.getString(3)); assertEquals(3, rs.getInt(4)); assertEquals(1, rs.getInt(5)); assertNotNull(rs.getObject(6))
                    }
                }
                connection.prepareStatement("SELECT column_id, archived_week_start FROM cards WHERE id=?").use { st ->
                    st.setString(1, archived.value); st.executeQuery().use { rs -> assertTrue(rs.next()); assertEquals(second.value, rs.getString(1)); assertEquals("2026-11-16", rs.getString(2)) }
                }
            }
        } finally { directory.toFile().deleteRecursively() }
    }

    @Test fun insertBeforeVisibleCardKeepsHiddenCompletedCardsInOrder() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val id = repo.createProject("Проект")
            val board = assertNotNull(repo.observeBoard(id).first())
            val source = board.columns[0].id
            val target = board.columns[1].id
            repo.addCard(source, "Перенос")
            listOf("Видимая", "Скрытая", "Следующая").forEach { repo.addCard(target, it) }
            val current = assertNotNull(repo.observeBoard(id).first())
            val moved = current.columns[0].cards.single().id
            val hidden = current.columns[1].cards[1].id
            val next = current.columns[1].cards[2].id
            repo.setCardDone(hidden, true)
            assertTrue(repo.moveCard(moved, target, next))
            val cards = assertNotNull(repo.observeBoard(id).first()).columns[1].cards
            assertEquals(listOf("Видимая", "Скрытая", "Перенос", "Следующая"), cards.map { it.title })
            assertTrue(cards[1].isDone)
        } finally { db.close() }
    }

    @Test fun rejectsUnavailablePositionsAndRollsBackJournalFailure() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Один")
            val otherProject = repo.createProject("Другой")
            val board = assertNotNull(repo.observeBoard(project).first())
            val otherBoard = assertNotNull(repo.observeBoard(otherProject).first())
            val source = board.columns[0].id; val target = board.columns[1].id; val other = otherBoard.columns[0].id
            repo.addCard(source, "A"); repo.addCard(source, "B"); repo.addCard(target, "C"); repo.addCard(other, "D")
            val snapshot = assertNotNull(repo.observeBoard(project).first())
            val a = snapshot.columns[0].cards[0].id
            val b = snapshot.columns[0].cards[1].id
            val c = snapshot.columns[1].cards.single().id
            val existing = db.boardDao().operationsFor(a.value).single()
            assertFalse(repo.moveCard(CardId("missing"), target, null))
            assertFalse(repo.moveCard(a, ColumnId("missing"), null))
            assertFalse(repo.moveCard(a, other, null))
            assertFalse(repo.moveCard(a, target, b))
            assertFalse(repo.moveCard(a, target, a))
            assertFalse(repo.moveCard(a, target, CardId("missing")))
            assertFailsWith<Exception> { db.boardDao().moveCard(a.value, target.value, c.value, 42, SortKeys::between) { _, _, _ -> listOf(existing) } }
            assertEquals(snapshot, assertNotNull(repo.observeBoard(project).first()))
            assertEquals(listOf(existing), db.boardDao().operationsFor(a.value))
            repo.addColumn(project, "Удалённая")
            val deletedTarget = assertNotNull(repo.observeBoard(project).first()).columns.last().id
            assertTrue(repo.deleteCustomColumn(deletedTarget))
            assertFalse(repo.moveCard(a, deletedTarget, null))
            repo.archiveProject(project)
            assertFalse(repo.moveCard(a, target, null))
            repo.restoreProject(project)
            assertEquals(snapshot.columns.map { it.cards }, assertNotNull(repo.observeBoard(project).first()).columns.map { it.cards })
        } finally { db.close() }
    }
}
