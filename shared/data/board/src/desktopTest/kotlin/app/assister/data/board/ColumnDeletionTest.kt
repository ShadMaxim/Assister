package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.OperationAction
import app.assister.domain.api.model.ColumnKind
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

class ColumnDeletionTest {
    @Test fun movesCardsInOrderAndKeepsArchivedCardAfterReopen() = runTest {
        val dir = Files.createTempDirectory("assister-delete-column")
        val file = dir.resolve("room.db")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            repo.addColumn(project, "На проверке")
            val board = assertNotNull(repo.observeBoard(project).first())
            val later = board.columns.single { it.kind == ColumnKind.Later }
            val custom = board.columns.single { it.kind == ColumnKind.Custom }
            repo.addCard(later.id, "Уже в Позже")
            repo.addCard(custom.id, "Первая")
            repo.addCard(custom.id, "В архиве")
            repo.addCard(custom.id, "Последняя")
            val original = assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == custom.id }.cards
            val archive = original[1]
            val collision = db.boardDao().operationsFor(archive.id.value).single()
            assertFalse(repo.deleteCustomColumn(later.id))
            assertFailsWith<Exception> {
                db.boardDao().deleteCustomColumn(custom.id.value, 42, SortKeys::after, { _, _, _ -> listOf(collision) }, collision)
            }
            assertEquals(original.map { it.id }, assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == custom.id }.cards.map { it.id })
            assertEquals(listOf("Уже в Позже"), assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == later.id }.cards.map { it.title })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
                c.prepareStatement("UPDATE cards SET archived_week_start='2026-11-16', deadline='2026-12-01', carry_count=3, description='сохранить' WHERE id=?").use { st ->
                    st.setString(1, archive.id.value); assertEquals(1, st.executeUpdate())
                }
            }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertTrue(repo.deleteCustomColumn(custom.id))
            assertFalse(repo.deleteCustomColumn(custom.id))
            val result = assertNotNull(repo.observeBoard(project).first())
            assertTrue(result.columns.none { it.id == custom.id })
            val remaining = result.columns.single { it.id == later.id }.cards
            assertEquals(listOf("Уже в Позже", "Первая", "Последняя"), remaining.map { it.title })
            assertEquals(listOf(original[0].id, original[2].id), remaining.drop(1).map { it.id })
            assertEquals(1, db.boardDao().operationsFor(custom.id.value).count { it.action == OperationAction.DELETE })
            for (card in original) {
                val changes = db.boardDao().operationsFor(card.id.value).filter { it.action == OperationAction.SET }
                assertEquals(setOf("column_id", "sort_key"), changes.map { it.field }.toSet())
                assertEquals(later.id.value, changes.single { it.field == "column_id" }.value)
            }
            db.close()
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertEquals(remaining.map { it.id }, assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == later.id }.cards.map { it.id })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
                c.prepareStatement("SELECT column_id,archived_week_start,deadline,carry_count,description,deleted_at FROM cards WHERE id=?").use { st ->
                    st.setString(1, archive.id.value)
                    st.executeQuery().use { rs ->
                        assertTrue(rs.next()); assertEquals(later.id.value, rs.getString(1)); assertEquals("2026-11-16", rs.getString(2))
                        assertEquals("2026-12-01", rs.getString(3)); assertEquals(3, rs.getInt(4)); assertEquals("сохранить", rs.getString(5))
                        assertEquals(null, rs.getObject(6))
                    }
                }
            }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun emptyCustomColumnCanBeDeletedAndSystemColumnsRemainProtected() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val id = repo.createProject("Проект")
            repo.addColumn(id, "Пустая")
            val board = assertNotNull(repo.observeBoard(id).first())
            val custom = board.columns.single { it.kind == ColumnKind.Custom }
            board.columns.filter { it.kind != ColumnKind.Custom }.forEach { assertFalse(repo.deleteCustomColumn(it.id)) }
            val later = board.columns.single { it.kind == ColumnKind.Later }
            assertTrue(repo.renameColumn(later.id, "Отложено"))
            assertTrue(repo.deleteCustomColumn(custom.id))
            assertFalse(repo.deleteCustomColumn(custom.id))
            assertEquals(listOf(ColumnKind.CurrentWeek, ColumnKind.NextWeek, ColumnKind.Later),
                assertNotNull(repo.observeBoard(id).first()).columns.map { it.kind })
        } finally { db.close() }
    }

    @Test fun absentLaterColumnLeavesSourceAndCardsUntouched() = runTest {
        val dir = Files.createTempDirectory("assister-delete-no-later")
        val file = dir.resolve("room.db")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open(); var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            repo.addColumn(project, "Колонка")
            val board = assertNotNull(repo.observeBoard(project).first())
            val later = board.columns.single { it.kind == ColumnKind.Later }
            val custom = board.columns.single { it.kind == ColumnKind.Custom }
            repo.addCard(custom.id, "Остаться")
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { c ->
                c.prepareStatement("UPDATE board_columns SET deleted_at=1 WHERE id=?").use { st -> st.setString(1, later.id.value); st.executeUpdate() }
            }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFalse(repo.deleteCustomColumn(custom.id))
            assertEquals("Остаться", assertNotNull(repo.observeBoard(project).first()).columns.single { it.id == custom.id }.cards.single().title)
            assertEquals(0, db.boardDao().operationsFor(custom.id.value).count { it.action == OperationAction.DELETE })
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
