package app.assister.data.board

import app.assister.core.auth.removeDeletedProfile
import app.assister.core.database.buildAssisterDatabase
import app.assister.core.platform.AppDirectories
import java.io.File
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class DeletedProfileTest {
    @Test fun onlyConfirmedProfileAndItsSidecarsAreRemoved() = runBlocking {
        val root = Files.createTempDirectory("h11-room").toFile()
        val paths = object : AppDirectories {
            override val databaseFile = File(root, "local.db").path
            override val prototypeFile = File(root, "prototype.db").path
            override fun cloudDatabaseFile(accountId: String) = File(root, "$accountId.db").path
        }
        try {
            val a = paths.cloudDatabaseFile(AccountA)
            val keep = listOf(paths.databaseFile, paths.cloudDatabaseFile("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"))
            File(paths.prototypeFile).writeText("original")
            for (file in keep + a) {
                val db = buildAssisterDatabase(file, Dispatchers.IO)
                try { db.boardDao().upsertMeta("marker", file) } finally { db.close() }
            }
            val files = listOf("-wal", "-shm", "-journal").map { File(a + it).apply { writeText("test") } }
            assertFailsWith<IllegalArgumentException> { paths.removeDeletedProfile("../local") }
            repeat(2) { paths.removeDeletedProfile(AccountA) }
            assertTrue((files + File(a)).none { it.exists() })
            assertEquals("original", File(paths.prototypeFile).readText())
            for (file in keep) {
                val db = buildAssisterDatabase(file, Dispatchers.IO)
                try { assertEquals(file, db.boardDao().meta("marker")) } finally { db.close() }
            }
        } finally { root.deleteRecursively() }
    }
}
