package app.assister.data.board

import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.domain.api.model.week.ReturnArchivedCardResult
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class SyncArchivedReturnClientTest {
    private val account = "51000000-0000-4000-8000-000000000001"
    private val workspace = "61000000-0000-4000-8000-000000000001"
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    private suspend fun seed(db: AssisterDatabase): SyncQueueEntity {
        val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
        val repo = RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
        val project = repo.createProject("Проект")
        val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
        repo.addCard(column, "Архив")
        val card = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
        assertTrue(repo.setCardDone(card, true))
        clock.instant = Instant.parse("2026-11-30T00:00:00Z")
        DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(LocalDate(2026, 11, 23))
        assertEquals(ReturnArchivedCardResult.Returned, repo.returnArchivedCardWithSyncPacket(card, account, workspace))
        return db.syncQueueDao().forWorkspace(account, workspace).single()
    }

    private class Transport : SyncArchivedReturnTransport {
        var response = SyncRpcResponse(200, "null")
        var failure: Exception? = null
        var calls = 0
        var body = ""
        override suspend fun post(body: String, accessToken: String): SyncRpcResponse {
            calls++
            this.body = body
            failure?.let { throw it }
            return response
        }
    }

    @Test fun lostResponseRemainsPendingAndRetryUsesSamePacket() = runTest {
        val db = inMemoryDatabase()
        try {
            val packet = seed(db)
            val transport = Transport()
            val runner = SyncArchivedReturnRunner(db.syncQueueDao(), SyncArchivedReturnClient(transport))
            val credentials = SyncCredentials(account, "token")
            transport.failure = IllegalStateException("response lost")
            assertEquals(ArchivedReturnSendResult.RetryLater, runner.sendOne(account, workspace, packet.operationId, credentials))
            val first = transport.body
            assertEquals(packet, db.syncQueueDao().forWorkspace(account, workspace).single())
            transport.failure = null
            transport.response = SyncRpcResponse(200, "\"accepted\"")
            assertEquals(ArchivedReturnSendResult.Accepted, runner.sendOne(account, workspace, packet.operationId, credentials))
            assertEquals(first, transport.body)
            val saved = db.syncQueueDao().forWorkspace(account, workspace).single()
            assertEquals(packet.operationId, saved.operationId)
            assertEquals(packet.payload, saved.payload)
            assertEquals("accepted", saved.state)
        } finally { db.close() }
    }

    @Test fun ambiguousAndChangedArchiveOutcomesKeepOriginalPacket() = runTest {
        val db = inMemoryDatabase()
        try {
            val packet = seed(db)
            val transport = Transport()
            val runner = SyncArchivedReturnRunner(db.syncQueueDao(), SyncArchivedReturnClient(transport))
            val credentials = SyncCredentials(account, "token")
            val outcomes = listOf(
                "already_returned" to ArchivedReturnSendResult.AlreadyReturned,
                "archive_changed" to ArchivedReturnSendResult.ArchiveChanged,
                "project_archived" to ArchivedReturnSendResult.ProjectArchived,
            )
            for ((body, expected) in outcomes) {
                transport.response = SyncRpcResponse(200, "\"$body\"")
                assertEquals(expected, runner.sendOne(account, workspace, packet.operationId, credentials))
                assertEquals(packet, db.syncQueueDao().forWorkspace(account, workspace).single())
            }
            transport.response = SyncRpcResponse(200, "{\"status\":\"accepted\"}")
            assertEquals(ArchivedReturnSendResult.Unconfirmed, runner.sendOne(account, workspace, packet.operationId, credentials))
            transport.response = SyncRpcResponse(400, "server details")
            assertEquals(ArchivedReturnSendResult.Unconfirmed, runner.sendOne(account, workspace, packet.operationId, credentials))
            transport.response = SyncRpcResponse(401, "")
            assertEquals(ArchivedReturnSendResult.NeedsAuthentication, runner.sendOne(account, workspace, packet.operationId, credentials))
            transport.response = SyncRpcResponse(503, "")
            assertEquals(ArchivedReturnSendResult.RetryLater, runner.sendOne(account, workspace, packet.operationId, credentials))
            assertEquals(packet, db.syncQueueDao().forWorkspace(account, workspace).single())
            transport.response = SyncRpcResponse(200, "\"conflict\"")
            assertEquals(ArchivedReturnSendResult.Conflict, runner.sendOne(account, workspace, packet.operationId, credentials))
            val rejected = db.syncQueueDao().forWorkspace(account, workspace).single()
            assertEquals("rejected", rejected.state)
            assertEquals("OPERATION_CONFLICT", rejected.failureCode)
            assertEquals(packet.payload, rejected.payload)
        } finally { db.close() }
    }

    @Test fun validationRejectsWrongAccountAndTamperedPayload() = runTest {
        val db = inMemoryDatabase()
        try {
            val packet = seed(db)
            val transport = Transport()
            val client = SyncArchivedReturnClient(transport)
            val credentials = SyncCredentials(account, "token")
            assertEquals(ArchivedReturnSendResult.NeedsAuthentication, client.send(packet, SyncCredentials(account, "")))
            assertEquals(ArchivedReturnSendResult.InvalidPacket, client.send(packet, SyncCredentials("52000000-0000-4000-8000-000000000002", "token")))
            assertEquals(ArchivedReturnSendResult.InvalidPacket, client.send(packet.copy(payload = packet.payload.replace(workspace, "62000000-0000-4000-8000-000000000002")), credentials))
            assertEquals(ArchivedReturnSendResult.InvalidPacket, client.send(packet.copy(payload = packet.payload.replace("y01_return_archived_card", "other")), credentials))
            assertEquals(ArchivedReturnSendResult.InvalidPacket, client.send(packet.copy(payload = packet.payload.replace("2026-11-23", "2026-11-24")), credentials))
            assertEquals(ArchivedReturnSendResult.InvalidPacket, client.send(packet.copy(state = "accepted"), credentials))
            assertEquals(0, transport.calls)
            transport.failure = CancellationException("cancel")
            try { client.send(packet, credentials); error("cancellation swallowed") } catch (_: CancellationException) { }
        } finally { db.close() }
    }

    @Test fun httpsTransportRejectsUnsafeBaseUrls() {
        assertFailsWith<IllegalArgumentException> { HttpsSyncArchivedReturnTransport("http://example.com", "key") }
        assertFailsWith<IllegalArgumentException> { HttpsSyncArchivedReturnTransport("https://example.com/path", "key") }
        assertFailsWith<IllegalArgumentException> { HttpsSyncArchivedReturnTransport("https://user@example.com", "key") }
        HttpsSyncArchivedReturnTransport("https://example.com", "key")
    }
}
