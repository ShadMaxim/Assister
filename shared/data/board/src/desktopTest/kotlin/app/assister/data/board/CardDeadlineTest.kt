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
}
