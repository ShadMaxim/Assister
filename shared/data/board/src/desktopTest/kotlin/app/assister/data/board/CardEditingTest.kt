package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.domain.api.model.CardId
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class CardEditingTest {
    @Test fun titleAndDescriptionPersistIndependently() = runTest {
        val dir = Files.createTempDirectory("assister-card-edit")
        try {
            val path = dir.resolve("db").toString()
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = path).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(column, "Старая")
            val id = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
            repo.setCardDone(id, true)
            assertFalse(repo.setCardTitle(id, " \t "))
            assertTrue(repo.setCardTitle(id, "  Новая  "))
            assertTrue(repo.setCardDescription(id, "Первая строка\nВторая строка"))
            assertTrue(repo.setCardTitle(id, "Новая"))
            val operations = db.boardDao().operationsFor(id.value)
            assertEquals(1, operations.count { it.field == "title" })
            assertEquals(1, operations.count { it.field == "description" })
            assertFalse(repo.setCardDescription(CardId("missing"), "Описание"))
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val result = assertNotNull(repo.observeBoard(project).first()).columns.first()
            assertEquals(column, result.id)
            assertEquals("Новая", result.cards.single().title)
            assertEquals("Первая строка\nВторая строка", result.cards.single().description)
            assertTrue(result.cards.single().isDone)
            assertTrue(repo.setCardDescription(id, ""))
            assertEquals("", assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().description)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
                connection.prepareStatement("UPDATE cards SET deleted_at=1 WHERE id=?").use { st -> st.setString(1, id.value); st.executeUpdate() }
            }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFalse(repo.setCardTitle(id, "Недоступна")); db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
