package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class SpeechPreferencesTest {
    @Test fun defaultsToEnabledAndPersistsAcrossReopen() = runTest {
        val dir = Files.createTempDirectory("assister-speech-preferences")
        val file = dir.resolve("room.db")
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).setDriver(BundledSQLiteDriver()).build()
        try {
            var db = open()
            var preferences = RoomSpeechPreferencesRepository(db.boardDao())
            assertEquals(true, preferences.observeContextEnabled().first())
            preferences.setContextEnabled(false)
            db.close()
            db = open(); preferences = RoomSpeechPreferencesRepository(db.boardDao())
            assertEquals(false, preferences.observeContextEnabled().first())
            preferences.setContextEnabled(true)
            db.close()
            db = open(); preferences = RoomSpeechPreferencesRepository(db.boardDao())
            assertEquals(true, preferences.observeContextEnabled().first())
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
