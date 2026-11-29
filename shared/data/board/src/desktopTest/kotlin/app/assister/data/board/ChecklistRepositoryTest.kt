package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.domain.api.model.ChecklistItemId
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class ChecklistRepositoryTest {
    @Test fun boardObservesChecklistAndRestoresItAfterRestart() = runTest {
        val dir = Files.createTempDirectory("assister-checklist-repository")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = dir.resolve("db").toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val columns = assertNotNull(repo.observeBoard(project).first()).columns
            repo.addCard(columns[0].id, "Задача")
            val cardId = assertNotNull(repo.observeBoard(project).first()).columns[0].cards.single().id
            assertTrue(repo.addChecklistItem(cardId, " Первый "))
            assertTrue(repo.addChecklistItem(cardId, "Второй"))
            var card = assertNotNull(repo.observeBoard(project).first()).columns[0].cards.single()
            assertEquals(listOf("Первый", "Второй"), card.checklist.map { it.title })
            val first = card.checklist[0].id; val second = card.checklist[1].id
            assertTrue(repo.setChecklistItemDone(first, true))
            assertTrue(repo.renameChecklistItem(second, "Новое название"))
            card = assertNotNull(repo.observeBoard(project).first()).columns[0].cards.single()
            assertEquals(listOf(true, false), card.checklist.map { it.isDone }); assertEquals(false, card.isDone)
            assertTrue(repo.moveCard(cardId, columns[1].id, null))
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            card = assertNotNull(repo.observeBoard(project).first()).columns[1].cards.single()
            assertEquals(listOf(first, second), card.checklist.map { it.id })
            assertEquals(listOf("Первый", "Новое название"), card.checklist.map { it.title })
            assertEquals(listOf(true, false), card.checklist.map { it.isDone })
            assertTrue(repo.deleteChecklistItem(first))
            assertEquals(listOf(second), assertNotNull(repo.observeBoard(project).first()).columns[1].cards.single().checklist.map { it.id })
            assertEquals(false, repo.setChecklistItemDone(ChecklistItemId("missing"), true))
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
    @Test fun simultaneousAddsHaveDistinctOrderedKeys() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(column, "Задача")
            val card = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
            assertTrue((1..8).map { n -> async { repo.addChecklistItem(card, "Пункт $n") } }.awaitAll().all { it })
            val items = db.checklistDao().observeItems(card.value).first()
            assertEquals(8, items.map { it.sortKey }.distinct().size)
            assertEquals(items.map { it.sortKey }.sorted(), items.map { it.sortKey })
        } finally { db.close() }
    }
}
