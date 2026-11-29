package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.OperationAction
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class ProjectDeletionPersistenceTest {
    @Test fun archivedWeekCardIsMarkedDeletedAndHistorySurvivesReopen() = runTest {
        val dir = Files.createTempDirectory("assister-delete-project")
        val file = dir.resolve("room.db")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
            var database = open()
            var repository = RoomBoardRepository(database.boardDao(), FixedClock(), database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())
            val id = repository.createProject("Удаляемый")
            val column = assertNotNull(repository.observeBoard(id).first()).columns.first()
            repository.addCard(column.id, "Завершённая")
            val card = assertNotNull(repository.observeBoard(id).first()).columns.first().cards.single()
            val history = database.boardDao().operationsFor(card.id.value)
            database.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.prepareStatement("UPDATE cards SET archived_week_start = '2026-11-16' WHERE id = ?").use { statement ->
                    statement.setString(1, card.id.value)
                    assertEquals(1, statement.executeUpdate())
                }
            }
            database = open()
            repository = RoomBoardRepository(database.boardDao(), FixedClock(), database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())
            repository.archiveProject(id)
            assertTrue(repository.deleteArchivedProject(id))
            database.close()
            database = open()
            repository = RoomBoardRepository(database.boardDao(), FixedClock(), database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())
            assertTrue(repository.observeArchivedProjects().first().isEmpty())
            assertNull(repository.observeBoard(id).first())
            assertFalse(repository.deleteArchivedProject(id))
            assertEquals(history, database.boardDao().operationsFor(card.id.value))
            assertEquals(1, database.boardDao().operationsFor(id.value).count { it.action == OperationAction.DELETE })
            database.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.prepareStatement("SELECT archived_week_start, deleted_at FROM cards WHERE id = ?").use { statement ->
                    statement.setString(1, card.id.value)
                    statement.executeQuery().use { result ->
                        assertTrue(result.next())
                        assertEquals("2026-11-16", result.getString(1))
                        assertNotNull(result.getObject(2))
                    }
                }
                connection.prepareStatement("SELECT deleted_at FROM board_columns WHERE id = ?").use { statement ->
                    statement.setString(1, column.id.value)
                    statement.executeQuery().use { result -> assertTrue(result.next()); assertNotNull(result.getObject(1)) }
                }
            }
        } finally { dir.toFile().deleteRecursively() }
    }
}
