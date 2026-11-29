package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.OperationAction
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class ColumnMoveTest {
    @Test fun movesAtEdgesAndBetweenColumnsAndPersistsAtomically() = runTest {
        val dir = Files.createTempDirectory("assister-move-column")
        val file = dir.resolve("room.db")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open(); var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val id = repo.createProject("Проект")
            repo.addColumn(id, "A"); repo.addColumn(id, "B")
            fun column(board: app.assister.domain.api.model.Board, name: String) = board.columns.single { it.title == name }
            var board = assertNotNull(repo.observeBoard(id).first())
            val first = board.columns.first(); val last = board.columns.last(); val a = column(board, "A"); val b = column(board, "B")
            repo.addCard(a.id, "Сохранить")
            assertFalse(repo.moveCustomColumn(first.id, null))
            assertFalse(repo.moveCustomColumn(a.id, ColumnId("missing")))
            val existing = db.boardDao().operationsFor(a.id.value).single()
            assertFailsWith<Exception> { db.boardDao().moveCustomColumn(a.id.value, first.id.value, 42, SortKeys::between) { existing } }
            assertEquals(listOf(first.id, board.columns[1].id, board.columns[2].id, a.id, b.id), assertNotNull(repo.observeBoard(id).first()).columns.map { it.id })
            assertTrue(repo.moveCustomColumn(a.id, first.id))
            board = assertNotNull(repo.observeBoard(id).first())
            assertEquals(listOf("A", "Текущая неделя", "Следующая неделя", "Позже", "B"), board.columns.map { it.title })
            assertTrue(repo.moveCustomColumn(b.id, board.columns[2].id))
            board = assertNotNull(repo.observeBoard(id).first())
            assertEquals(listOf("A", "Текущая неделя", "B", "Следующая неделя", "Позже"), board.columns.map { it.title })
            assertTrue(repo.moveCustomColumn(a.id, null))
            val count = db.boardDao().operationsFor(a.id.value).count { it.action == OperationAction.SET && it.field == "sort_key" }
            assertTrue(repo.moveCustomColumn(a.id, null))
            assertTrue(repo.moveCustomColumn(a.id, a.id))
            assertEquals(count, db.boardDao().operationsFor(a.id.value).count { it.action == OperationAction.SET && it.field == "sort_key" })
            val expected = assertNotNull(repo.observeBoard(id).first()).columns.map { it.id }
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            board = assertNotNull(repo.observeBoard(id).first())
            assertEquals(expected, board.columns.map { it.id })
            assertEquals(listOf(ColumnKind.CurrentWeek, ColumnKind.NextWeek, ColumnKind.Later), board.columns.filter { it.kind != ColumnKind.Custom }.map { it.kind })
            assertEquals("Сохранить", board.columns.single { it.id == a.id }.cards.single().title)
            assertEquals("B", last.title)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
