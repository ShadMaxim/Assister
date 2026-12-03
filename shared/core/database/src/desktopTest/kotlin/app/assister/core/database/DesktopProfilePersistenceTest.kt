package app.assister.core.database

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class DesktopProfilePersistenceTest {
    @Test
    fun profileDatabasePersistsDataAcrossReopen() = runBlocking {
        val directory = Files.createTempDirectory("assister-profile-test")
        val databaseFile = directory.resolve("assister-room.db")
        try {
            // Тот же путь открытия, что у рабочей базы в DatabaseBindings.
            fun openDatabase() = buildAssisterDatabase(databaseFile.toString(), Dispatchers.IO)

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
