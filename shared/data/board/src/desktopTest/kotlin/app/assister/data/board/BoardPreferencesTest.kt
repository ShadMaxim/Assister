package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.runTest

class BoardPreferencesTest {
    @Test fun filterDefaultsOnAndPersistsWithoutChangingProjects() = runTest {
        val dir = Files.createTempDirectory("assister-board-preferences")
        val file = dir.resolve("room.db")
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var preferences = RoomBoardPreferencesRepository(db.boardDao())
            val repository = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repository.createProject("Проект")
            val before = db.boardDao().operationsFor(project.value)
            assertEquals(true, preferences.observeHideCompleted().first())
            val updates = Channel<Boolean>(Channel.UNLIMITED)
            val subscription = backgroundScope.launch(Dispatchers.Default) { preferences.observeHideCompleted().collect { updates.send(it) } }
            assertEquals(true, withContext(Dispatchers.Default) { withTimeout(5_000) { updates.receive() } })
            preferences.setHideCompleted(false)
            assertEquals(false, withContext(Dispatchers.Default) { withTimeout(5_000) { updates.receive() } })
            preferences.setHideCompleted(true)
            assertEquals(true, withContext(Dispatchers.Default) { withTimeout(5_000) { updates.receive() } })
            subscription.cancel()
            assertEquals(true, preferences.observeHideCompleted().first())
            assertEquals(before, db.boardDao().operationsFor(project.value))
            db.close()
            db = open(); preferences = RoomBoardPreferencesRepository(db.boardDao())
            assertEquals(true, preferences.observeHideCompleted().first())
            assertEquals("Проект", RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao()).observeProjects().first().single().name)
            preferences.setHideCompleted(false)
            assertEquals(false, preferences.observeHideCompleted().first())
            assertEquals(null, preferences.observeWeeklyTarget().first())
            preferences.setWeeklyTarget(12)
            assertEquals(12, preferences.observeWeeklyTarget().first())
            preferences.setWeeklyTarget(null)
            assertEquals(null, preferences.observeWeeklyTarget().first())
            db.close()
            db = open(); preferences = RoomBoardPreferencesRepository(db.boardDao())
            assertEquals(false, preferences.observeHideCompleted().first())
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
