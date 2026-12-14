package app.assister.data.board

import app.assister.core.database.entity.SyncSessionEntity

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.AssisterMigrations
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.core.database.dao.EnqueueResult
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlin.test.assertNotNull
import kotlin.test.assertFailsWith

class SyncQueueMigrationTest {
    @Test fun version20PreservesDeletionAndRestoresDeferredWeek() = runTest {
        val dir = Files.createTempDirectory("assister-sync-v20")
        val file = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = file)
            .addMigrations(*AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
        var db = open()
        val old = app.assister.core.database.CardConflictEntity("old", "a", "w", "card", "Title", null, 2, "text", false)
        val week = old.copy(operationId = "move", proposed = null, targetWeek = "2026-12-07", suggestedWeek = "2026-12-14")
        try {
            for (id in listOf("old", "move")) db.syncQueueDao().enqueue(SyncQueueEntity(
                operationId = id, accountId = "a", workspaceId = "w", protocolVersion = 1,
                payload = "original", state = "pending", createdAt = 1))
            db.syncQueueDao().rejectDeleted(old)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("ALTER TABLE card_conflicts DROP COLUMN targetWeek")
                    sql.execute("ALTER TABLE card_conflicts DROP COLUMN suggestedWeek")
                    sql.execute("PRAGMA user_version = 20")
                }
            }
            db = open()
            assertEquals(old, db.syncQueueDao().conflict("a", "w", "old"))
            db.syncQueueDao().rejectWeek(week)
            db.syncQueueDao().finish("a", "w", "move", null)
            db.close()
            db = open()
            assertEquals(week.copy(seen = true), db.syncQueueDao().conflict("a", "w", "move"))
            assertEquals(0, db.syncQueueDao().retryRejected("a", "w", "move"))
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun version19KeepsConflictAcrossRestartWithoutRequeuing() = runTest {
        val dir = Files.createTempDirectory("assister-sync-v19")
        val file = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = file)
            .addMigrations(*AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
        var db = open()
        try {
            db.syncQueueDao().enqueue(SyncQueueEntity(operationId = "op", accountId = "a", workspaceId = "w",
                protocolVersion = 1, payload = "original", state = "pending", createdAt = 1))
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("DROP TABLE card_conflicts")
                    sql.execute("PRAGMA user_version = 19")
                }
            }
            db = open()
            val row = app.assister.core.database.CardConflictEntity("op", "a", "w", "old", "Title", null, 2, "line 1\nline 2", false)
            db.syncQueueDao().rejectDeleted(row)
            db.syncQueueDao().finish("a", "w", "op", null)
            db.close()
            db = open()
            val dao = db.syncQueueDao()
            assertEquals(row.copy(seen = true), dao.conflict("a", "w", "op"))
            assertEquals(null, dao.conflict("other", "w", "op"))
            assertEquals(0, dao.retryRejected("a", "w", "op"))
            assertEquals("original", dao.unsent("a", "w").first().single().payload)
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun version18PreservesQueueAndHistoryRetainsLastSuccessAfterPruning() = runTest {
        val dir = Files.createTempDirectory("assister-sync-v18")
        val file = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = file)
            .addMigrations(*AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
        var db = open()
        try {
            db.syncQueueDao().enqueue(SyncQueueEntity(operationId = "legacy", accountId = "a", workspaceId = "w",
                protocolVersion = 1, payload = "preserved", state = "pending", createdAt = 1))
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("DROP TABLE sync_sessions")
                    sql.execute("PRAGMA user_version = 18")
                }
            }
            db = open()
            val dao = db.syncQueueDao()
            assertEquals("preserved", dao.unsent("a", "w").first().single().payload)
            val success = SyncSessionEntity(account = "a", workspace = "w", finished = 7L, lastSuccess = 7L,
                accepted = 0, pending = 0, rejected = 0, result = "Success", revision = 2L)
            dao.record(success)
            dao.record(success.copy(account = "b"))
            repeat(101) { dao.record(success.copy(finished = it + 8L, lastSuccess = null, result = "Offline")) }
            db.close()
            db = open()
            val history = db.syncQueueDao().history("a", "w").first()
            assertEquals(100, history.size)
            assertEquals(108L, history.first().finished)
            assertEquals(7L, history.first().lastSuccess)
            assertEquals(1, db.syncQueueDao().history("b", "w").first().size)
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun version16QueueMigratesWithoutLosingPackets() = runTest {
        val dir = Files.createTempDirectory("assister-sync-v16")
        val file = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = file)
            .addMigrations(*AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
        try {
            var db = open()
            val packet = SyncQueueEntity(operationId = "legacy", accountId = "a", workspaceId = "w", protocolVersion = 1, payload = "data", state = "pending", createdAt = 1)
            db.syncQueueDao().enqueue(packet)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("ALTER TABLE sync_queue DROP COLUMN failure_code")
                    sql.execute("PRAGMA user_version = 16")
                }
            }
            db = open()
            val saved = db.syncQueueDao().forWorkspace("a", "w").single()
            assertEquals("legacy", saved.operationId)
            assertEquals("data", saved.payload)
            assertEquals(null, saved.failureCode)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun packetAndCardEditCommitOrRollbackTogether() = runTest {
        val db = Room.inMemoryDatabaseBuilder<AssisterDatabase>().setDriver(BundledSQLiteDriver()).build()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first()
            repo.addCard(column.id, "До")
            val card = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
            val historyBefore = db.boardDao().operationsFor(card.value)
            val packet = SyncQueueEntity(operationId = "atomic", accountId = "a", workspaceId = "w", protocolVersion = 1, payload = "title:После", state = "pending", createdAt = 1)
            assertFailsWith<IllegalStateException> {
                db.syncQueueDao().applyAndEnqueue(packet) {
                    check(repo.setCardTitle(card, "После"))
                    error("simulated failure")
                }
            }
            assertEquals("До", assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().title)
            assertEquals(historyBefore, db.boardDao().operationsFor(card.value))
            assertTrue(db.syncQueueDao().forWorkspace("a", "w").isEmpty())
            assertEquals(EnqueueResult.INSERTED, db.syncQueueDao().applyAndEnqueue(packet) { check(repo.setCardTitle(card, "После")) })
            assertEquals(EnqueueResult.ALREADY_PRESENT, db.syncQueueDao().applyAndEnqueue(packet) { error("duplicate action ran") })
            assertEquals(EnqueueResult.CONFLICT, db.syncQueueDao().applyAndEnqueue(packet.copy(payload = "different")) { error("conflicting action ran") })
            assertEquals("После", assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().title)
            assertEquals(1, db.syncQueueDao().forWorkspace("a", "w").size)
        } finally { db.close() }
    }

    @Test fun oldHistorySurvivesMigrationAndQueueSurvivesReopenInOrder() = runTest {
        val dir = Files.createTempDirectory("assister-sync-queue")
        val file = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = file)
            .addMigrations(*AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
        try {
            var db = open()
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val history = db.boardDao().operationsFor(project.value)
            assertTrue(history.isNotEmpty())
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("DROP TABLE sync_queue")
                    sql.execute("PRAGMA user_version = 15")
                }
            }
            db = open()
            assertEquals(history, db.boardDao().operationsFor(project.value))
            assertTrue(db.syncQueueDao().forWorkspace("account-a", "workspace-a").isEmpty())
            val first = SyncQueueEntity(operationId = "one", accountId = "account-a", workspaceId = "workspace-a", protocolVersion = 1, payload = "first", state = "pending", createdAt = 1)
            val second = first.copy(operationId = "two", payload = "second")
            assertEquals(EnqueueResult.INSERTED, db.syncQueueDao().enqueue(first))
            assertEquals(EnqueueResult.ALREADY_PRESENT, db.syncQueueDao().enqueue(first))
            assertEquals(EnqueueResult.CONFLICT, db.syncQueueDao().enqueue(first.copy(payload = "changed")))
            assertEquals(EnqueueResult.CONFLICT, db.syncQueueDao().enqueue(first.copy(accountId = "account-b")))
            assertFailsWith<IllegalArgumentException> { db.syncQueueDao().enqueue(first.copy(operationId = " ")) }
            assertFailsWith<IllegalArgumentException> { db.syncQueueDao().enqueue(first.copy(state = "accepted")) }
            val concurrent = first.copy(operationId = "parallel", accountId = "account-c")
            val results = (1..2).map { async(Dispatchers.Default) { db.syncQueueDao().enqueue(concurrent) } }.awaitAll()
            assertEquals(setOf(EnqueueResult.INSERTED, EnqueueResult.ALREADY_PRESENT), results.toSet())
            assertEquals(1, db.syncQueueDao().forWorkspace("account-c", "workspace-a").size)
            assertEquals(EnqueueResult.INSERTED, db.syncQueueDao().enqueue(second))
            assertEquals(EnqueueResult.INSERTED, db.syncQueueDao().enqueue(first.copy(operationId = "other", accountId = "account-b")))
            db.close()
            db = open()
            val saved = db.syncQueueDao().forWorkspace("account-a", "workspace-a")
            assertEquals(listOf("one", "two"), saved.map { it.operationId })
            assertTrue(saved[0].sequence < saved[1].sequence)
            assertEquals(listOf("first", "second"), saved.map { it.payload })
            assertEquals(1, db.syncQueueDao().forWorkspace("account-b", "workspace-a").size)
            val queue = db.syncQueueDao()
            assertEquals(0, queue.markAccepted("account-b", "workspace-a", "one"))
            assertEquals(0, queue.markAccepted("account-a", "wrong-workspace", "one"))
            assertEquals(1, queue.markRejected("account-a", "workspace-a", "one", "INVALID_DATA"))
            assertEquals(0, queue.markAccepted("account-a", "workspace-a", "one"))
            assertEquals("INVALID_DATA", queue.forWorkspace("account-a", "workspace-a").first().failureCode)
            db.close()
            db = open()
            assertEquals("INVALID_DATA", db.syncQueueDao().forWorkspace("account-a", "workspace-a").first().failureCode)
            val reopenedQueue = db.syncQueueDao()
            assertEquals(1, reopenedQueue.retryRejected("account-a", "workspace-a", "one"))
            assertEquals(0, reopenedQueue.retryRejected("account-a", "workspace-a", "one"))
            assertEquals(1, reopenedQueue.markAccepted("account-a", "workspace-a", "one"))
            assertEquals(0, reopenedQueue.markRejected("account-a", "workspace-a", "one", "INVALID_DATA"))
            assertEquals(EnqueueResult.ALREADY_PRESENT, reopenedQueue.enqueue(first))
            val updated = reopenedQueue.forWorkspace("account-a", "workspace-a")
            assertEquals(listOf("accepted", "pending"), updated.map { it.state })
            assertEquals(listOf(null, null), updated.map { it.failureCode })
            assertFailsWith<IllegalArgumentException> { reopenedQueue.markRejected("account-a", "workspace-a", "two", "raw error with spaces") }
            assertEquals(listOf("one", "two"), updated.map { it.operationId })
            assertEquals(listOf("first", "second"), updated.map { it.payload })
            db.close()
            db = open()
            assertEquals(listOf("accepted", "pending"), db.syncQueueDao().forWorkspace("account-a", "workspace-a").map { it.state })
            assertEquals(history, db.boardDao().operationsFor(project.value))
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
