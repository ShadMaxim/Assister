package app.assister.core.database

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.test.assertIs
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CompletableDeferred
import app.assister.core.platform.AppDirectories
import app.assister.core.platform.cloudProfileDirectoryName
import kotlin.test.assertNull
import kotlin.test.assertFailsWith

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
    @Test
    fun switchingWaitsForUiDisposalBeforeClosingOldSession() = runBlocking {
        val directory = Files.createTempDirectory("assister-profile-ui")
        val dirs = object : AppDirectories {
            override val databaseFile = directory.resolve("local.db").toString()
            override val prototypeFile: String? = null
            override fun cloudDatabaseFile(accountId: String) = directory.resolve(cloudProfileDirectoryName(accountId) + ".db").toString()
        }
        val hiding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val manager = ProfileDatabaseSessions(dirs, Dispatchers.IO) { hiding.complete(Unit); release.await() }
        try {
            val local = manager.switchTo(DatabaseProfile.Local)
            local.database.boardDao().upsertMeta("marker", "local")
            val transition = async { manager.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")) }
            withTimeout(5_000) { hiding.await() }
            assertEquals(ProfileDatabaseState.Hidden, manager.state.value)
            assertEquals("local", local.database.boardDao().meta("marker"))
            release.complete(Unit)
            val next = withTimeout(5_000) { transition.await() }
            assertNull(next.database.boardDao().meta("marker"))
        } finally {
            release.complete(Unit)
            manager.close()
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun sessionIsHiddenWhileOldObserversAreClosing() = runBlocking {
        val directory = Files.createTempDirectory("assister-profile-hidden")
        val dirs = object : AppDirectories {
            override val databaseFile = directory.resolve("local.db").toString()
            override val prototypeFile: String? = null
            override fun cloudDatabaseFile(accountId: String) = directory.resolve(cloudProfileDirectoryName(accountId) + ".db").toString()
        }
        val manager = ProfileDatabaseSessions(dirs, Dispatchers.IO) {}
        val started = CompletableDeferred<Unit>()
        val closing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            val local = manager.switchTo(DatabaseProfile.Local)
            local.scope.launch {
                try { started.complete(Unit); awaitCancellation() }
                finally { withContext(NonCancellable) { closing.complete(Unit); release.await() } }
            }
            started.await()
            val transition = async { manager.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")) }
            withTimeout(5_000) { closing.await() }
            assertEquals(ProfileDatabaseState.Hidden, manager.state.value)
            release.complete(Unit)
            val next = withTimeout(5_000) { transition.await() }
            assertEquals(next, assertIs<ProfileDatabaseState.Active>(manager.state.value).session)
            manager.close()
            assertEquals(ProfileDatabaseState.Hidden, manager.state.value)
        } finally {
            release.complete(Unit)
            manager.close()
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun switchingClosesObserversAndKeepsLocalAndAccountsSeparate() = runBlocking {
        val directory = Files.createTempDirectory("assister-profile-switch")
        val dirs = object : AppDirectories {
            override val databaseFile = directory.resolve("local.db").toString()
            override val prototypeFile: String? = null
            override fun cloudDatabaseFile(accountId: String) = directory.resolve(cloudProfileDirectoryName(accountId) + ".db").toString()
        }
        val manager = ProfileDatabaseSessions(dirs, Dispatchers.IO) {}
        val a = "11111111-aaaa-4aaa-8aaa-111111111111"
        val b = "22222222-bbbb-4bbb-8bbb-222222222222"
        try {
            val local = manager.switchTo(DatabaseProfile.Local)
            local.database.boardDao().upsertMeta("marker", "local")
            val started = CompletableDeferred<Unit>()
            val stopped = CompletableDeferred<Unit>()
            local.scope.launch {
                try { started.complete(Unit); awaitCancellation() } finally { stopped.complete(Unit) }
            }
            started.await()
            val nested = local.scope.async {
                assertFailsWith<IllegalStateException> { manager.switchTo(DatabaseProfile.Cloud(a)) }
            }
            withTimeout(5_000) { nested.await() }
            assertEquals("local", local.database.boardDao().meta("marker"))
            val first = manager.switchTo(DatabaseProfile.Cloud(a))
            assertEquals(true, stopped.isCompleted)
            assertNull(first.database.boardDao().meta("marker"))
            first.database.boardDao().upsertMeta("marker", "a")
            assertFailsWith<IllegalArgumentException> { manager.switchTo(DatabaseProfile.Cloud("../bad")) }
            assertEquals("a", first.database.boardDao().meta("marker"))
            val second = manager.switchTo(DatabaseProfile.Cloud(b))
            assertNull(second.database.boardDao().meta("marker"))
            second.database.boardDao().upsertMeta("marker", "b")
            assertEquals("a", manager.switchTo(DatabaseProfile.Cloud(a)).database.boardDao().meta("marker"))
            assertEquals("local", manager.switchTo(DatabaseProfile.Local).database.boardDao().meta("marker"))
        } finally {
            manager.close()
            directory.toFile().deleteRecursively()
        }
    }
}
