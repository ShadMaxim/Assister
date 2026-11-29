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

class ColumnRenamePersistenceTest {
    @Test fun renamePreservesKindCardsAndJournalAfterReopen() = runTest {
        val dir = Files.createTempDirectory("assister-rename-column")
        val file = dir.resolve("room.db")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val id = repo.createProject("Проект")
            repo.addColumn(id, "Пользовательская")
            val old = assertNotNull(repo.observeBoard(id).first())
            val custom = old.columns.last()
            assertTrue(repo.renameColumn(custom.id, "Проверка"))
            val column = old.columns.first()
            repo.addCard(column.id, "Карточка")
            val previousOp = db.boardDao().operationsFor(column.id.value).single()
            assertFailsWith<Exception> { db.boardDao().renameColumn(column.id.value, "Сбой", 42, previousOp) }
            assertEquals(column.title, assertNotNull(repo.observeBoard(id).first()).columns.first().title)
            assertTrue(repo.renameColumn(column.id, "План"))
            assertFalse(repo.renameColumn(column.id, "План"))
            assertFalse(repo.renameColumn(ColumnId("missing"), "Имя"))
            val operations = db.boardDao().operationsFor(column.id.value)
            assertEquals(1, operations.count { it.action == OperationAction.SET && it.field == "title" && it.value == "План" })
            db.close()
            db = open()
            repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val result = assertNotNull(repo.observeBoard(id).first())
            assertEquals(old.columns.map { it.id }, result.columns.map { it.id })
            assertEquals("План", result.columns.first().title)
            assertEquals(ColumnKind.CurrentWeek, result.columns.first().kind)
            assertEquals("Проверка", result.columns.last().title)
            assertEquals(ColumnKind.Custom, result.columns.last().kind)
            assertEquals("Карточка", result.columns.first().cards.single().title)
            assertEquals(operations, db.boardDao().operationsFor(column.id.value))
            repo.archiveProject(id)
            assertFalse(repo.renameColumn(column.id, "Архив"))
            repo.restoreProject(id)
            assertEquals("План", assertNotNull(repo.observeBoard(id).first()).columns.first().title)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
