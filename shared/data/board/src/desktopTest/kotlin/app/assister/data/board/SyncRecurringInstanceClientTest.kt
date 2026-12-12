package app.assister.data.board

import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.SyncQueueEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SyncRecurringInstanceClientTest {
    private val account = "51000000-0000-4000-8000-000000000001"
    private val workspace = "61000000-0000-4000-8000-000000000001"

    private suspend fun seed(db: AssisterDatabase): SyncQueueEntity {
        val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
        val project = repo.createProject("Проект")
        val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
        repo.addCard(column, "Повторение")
        val id = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
        assertTrue(repo.addChecklistItem(id, "Шаг"))
        assertTrue(repo.setCardWeeklyRecurrence(id, true))
        assertEquals(1, repo.materializeRecurringCardsWithSyncPackets(LocalDate(2026, 11, 23), account, workspace))
        return db.syncQueueDao().forWorkspace(account, workspace).single()
    }

    private fun cardId(packet: SyncQueueEntity): String = Json.parseToJsonElement(packet.payload).jsonObject
        .getValue("params").jsonObject.getValue("p_snapshot").jsonObject.getValue("id").jsonPrimitive.content

    private class Transport : SyncRecurringInstanceTransport {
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

    @Test fun lostResponseRemainsPendingAndRetryConfirmsSameInstance() = runTest {
        val db = inMemoryDatabase()
        try {
            val packet = seed(db)
            val transport = Transport()
            val runner = SyncRecurringInstanceRunner(db.syncQueueDao(), SyncRecurringInstanceClient(transport))
            val credentials = SyncCredentials(account, "token")
            transport.failure = IllegalStateException("response lost")
            assertEquals(RecurringSendResult.RetryLater, runner.sendOne(account, workspace, packet.operationId, credentials))
            val first = transport.body
            assertEquals("pending", db.syncQueueDao().forWorkspace(account, workspace).single().state)
            transport.failure = null
            transport.response = SyncRpcResponse(200, """{"status":"accepted","card_id":"${cardId(packet)}"}""")
            assertEquals(RecurringSendResult.Accepted, runner.sendOne(account, workspace, packet.operationId, credentials))
            assertEquals(first, transport.body)
            val saved = db.syncQueueDao().forWorkspace(account, workspace).single()
            assertEquals(packet.payload, saved.payload)
            assertEquals(packet.operationId, saved.operationId)
            assertEquals("accepted", saved.state)
        } finally { db.close() }
    }

    @Test fun duplicateAndAmbiguousResponsesNeverConfirmOrEraseLocalPacket() = runTest {
        val db = inMemoryDatabase()
        try {
            val packet = seed(db)
            val transport = Transport()
            val runner = SyncRecurringInstanceRunner(db.syncQueueDao(), SyncRecurringInstanceClient(transport))
            val credentials = SyncCredentials(account, "token")
            transport.response = SyncRpcResponse(200, """{"status":"duplicate","existing_card_id":"other-device"}""")
            assertEquals(RecurringSendResult.Duplicate("other-device"), runner.sendOne(account, workspace, packet.operationId, credentials))
            assertEquals(packet, db.syncQueueDao().forWorkspace(account, workspace).single())
            transport.response = SyncRpcResponse(200, """{"status":"accepted","card_id":"other-device"}""")
            assertEquals(RecurringSendResult.Unconfirmed, runner.sendOne(account, workspace, packet.operationId, credentials))
            transport.response = SyncRpcResponse(200, """{"status":"duplicate","existing_card_id":""}""")
            assertEquals(RecurringSendResult.Unconfirmed, runner.sendOne(account, workspace, packet.operationId, credentials))
            transport.response = SyncRpcResponse(400, "server details")
            assertEquals(RecurringSendResult.Unconfirmed, runner.sendOne(account, workspace, packet.operationId, credentials))
            assertEquals(packet, db.syncQueueDao().forWorkspace(account, workspace).single())
            assertTrue(db.boardDao().operationsFor(cardId(packet)).isNotEmpty())
        } finally { db.close() }
    }

    @Test fun validationPreventsWrongProfileAndTamperingBeforeNetwork() = runTest {
        val db = inMemoryDatabase()
        try {
            val packet = seed(db)
            val transport = Transport()
            val client = SyncRecurringInstanceClient(transport)
            val credentials = SyncCredentials(account, "token")
            assertEquals(RecurringSendResult.NeedsAuthentication, client.send(packet, SyncCredentials(account, "")))
            assertEquals(RecurringSendResult.InvalidPacket, client.send(packet, SyncCredentials("52000000-0000-4000-8000-000000000002", "token")))
            assertEquals(RecurringSendResult.InvalidPacket, client.send(packet.copy(payload = packet.payload.replace(workspace, "62000000-0000-4000-8000-000000000002")), credentials))
            assertEquals(RecurringSendResult.InvalidPacket, client.send(packet.copy(payload = packet.payload.replace("y01_create_recurring_instance", "other")), credentials))
            assertEquals(RecurringSendResult.InvalidPacket, client.send(packet.copy(payload = packet.payload.replace("2026-11-23", "2026-11-24")), credentials))
            assertEquals(RecurringSendResult.InvalidPacket, client.send(packet.copy(state = "accepted"), credentials))
            assertEquals(0, transport.calls)
            assertFalse(credentials.toString().contains("token"))
            transport.failure = CancellationException("cancel")
            try { client.send(packet, credentials); error("cancellation swallowed") } catch (_: CancellationException) { }
        } finally { db.close() }
    }

    @Test fun httpsTransportRejectsUnsafeBaseUrls() {
        assertFailsWith<IllegalArgumentException> { HttpsSyncRecurringInstanceTransport("http://example.com", "key") }
        assertFailsWith<IllegalArgumentException> { HttpsSyncRecurringInstanceTransport("https://example.com/path", "key") }
        assertFailsWith<IllegalArgumentException> { HttpsSyncRecurringInstanceTransport("https://user@example.com", "key") }
        HttpsSyncRecurringInstanceTransport("https://example.com", "key")
    }
}
