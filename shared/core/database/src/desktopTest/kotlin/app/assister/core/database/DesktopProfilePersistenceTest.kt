package app.assister.core.database

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

class DesktopProfilePersistenceTest {
    @Test
    fun profileDatabasePersistsDataAcrossReopen() = runBlocking {
        val directory = Files.createTempDirectory("assister-profile-test")
        val databaseFile = directory.resolve("assister-room.db")
        try {
            fun openDatabase() = Room.databaseBuilder<AssisterDatabase>(databaseFile.toString())
                .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13)
                .setDriver(BundledSQLiteDriver())
                .build()

            val first = openDatabase()
            first.boardDao().upsertMeta("profile-marker", "Persisted")
            first.close()

            val reopened = openDatabase()
            try {
                assertEquals("Persisted", reopened.boardDao().meta("profile-marker"))
            } finally {
                reopened.close()
            }
        } finally {
            Files.list(directory).use { files -> files.forEach(Files::deleteIfExists) }
            Files.deleteIfExists(directory)
        }
    }
}
