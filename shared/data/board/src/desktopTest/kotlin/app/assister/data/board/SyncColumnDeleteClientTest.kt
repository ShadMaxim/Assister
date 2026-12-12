package app.assister.data.board

import app.assister.core.database.entity.SyncQueueEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SyncColumnDeleteClientTest {
    private val account = "51000000-0000-4000-8000-000000000001"
    private val workspace = "61000000-0000-4000-8000-000000000001"
    private val operation = "71000000-0000-4000-8000-000000000001"
    private fun packet() = SyncQueueEntity(operationId = operation, accountId = account, workspaceId = workspace,
        protocolVersion = 1, payload = """{"rpc":"y01_delete_column","params":{"p_workspace":"$workspace","p_operation":"$operation","p_column":"source","p_target":"later","p_moves":[{"id":"card","sort_key":"x"}]}}""", state = "pending", createdAt = 1)
    private class Transport : SyncColumnDeleteTransport {
        var response = SyncRpcResponse(200, "\"accepted\"")
        var calls = 0
        var body = ""
        var token = ""
        var failure: Exception? = null
        override suspend fun post(body: String, accessToken: String): SyncRpcResponse {
            calls++
            this.body = body
            token = accessToken
            failure?.let { throw it }
            return response
        }
    }

    @Test fun sendsOnlyValidatedParamsAndConfirmsOnlyExplicitServerResult() = runTest {
        val transport = Transport()
        val client = SyncColumnDeleteClient(transport)
        val credentials = SyncCredentials(account, "secret-token")
        assertEquals(SyncSendResult.Accepted, client.send(packet(), credentials))
        assertEquals("secret-token", transport.token)
        val params = Json.parseToJsonElement(transport.body).jsonObject
        assertEquals(operation, params.getValue("p_operation").jsonPrimitive.content)
        assertFalse(params.containsKey("rpc"))
        assertFalse(credentials.toString().contains("secret-token"))
        assertFalse(SyncRpcResponse(400, "secret").toString().contains("secret"))
        transport.response = SyncRpcResponse(200, "\"conflict\"")
        assertEquals(SyncSendResult.Conflict, client.send(packet(), credentials))
        transport.response = SyncRpcResponse(200, "null")
        assertEquals(SyncSendResult.Unconfirmed, client.send(packet(), credentials))
        transport.response = SyncRpcResponse(200, "{\"error\":true}")
        assertEquals(SyncSendResult.Unconfirmed, client.send(packet(), credentials))
        transport.response = SyncRpcResponse(401, "")
        assertEquals(SyncSendResult.NeedsAuthentication, client.send(packet(), credentials))
        transport.response = SyncRpcResponse(429, "")
        assertEquals(SyncSendResult.RetryLater, client.send(packet(), credentials))
        transport.response = SyncRpcResponse(503, "")
        assertEquals(SyncSendResult.RetryLater, client.send(packet(), credentials))
        transport.response = SyncRpcResponse(400, "sensitive detail")
        assertEquals(SyncSendResult.Unconfirmed, client.send(packet(), credentials))
        transport.failure = IllegalStateException("sensitive detail")
        assertEquals(SyncSendResult.RetryLater, client.send(packet(), credentials))
        transport.failure = CancellationException("cancel")
        try { client.send(packet(), credentials); error("cancellation swallowed") } catch (_: CancellationException) { }
    }

    @Test fun blocksWrongAccountTamperedPayloadAndUnknownOperationsBeforeNetwork() = runTest {
        val transport = Transport()
        val client = SyncColumnDeleteClient(transport)
        val credentials = SyncCredentials(account, "token")
        assertEquals(SyncSendResult.NeedsAuthentication, client.send(packet(), SyncCredentials(account, "")))
        assertEquals(SyncSendResult.InvalidPacket, client.send(packet(), SyncCredentials("52000000-0000-4000-8000-000000000002", "token")))
        assertEquals(SyncSendResult.InvalidPacket, client.send(packet().copy(payload = packet().payload.replace(workspace, "62000000-0000-4000-8000-000000000002")), credentials))
        assertEquals(SyncSendResult.InvalidPacket, client.send(packet().copy(payload = packet().payload.replace("y01_delete_column", "other")), credentials))
        assertEquals(SyncSendResult.InvalidPacket, client.send(packet().copy(payload = packet().payload.replace("{\"id\":\"card\",\"sort_key\":\"x\"}", "{\"id\":\"card\",\"sort_key\":\"x\"},{\"id\":\"card\",\"sort_key\":\"y\"}")), credentials))
        assertEquals(SyncSendResult.InvalidPacket, client.send(packet().copy(state = "accepted"), credentials))
        assertEquals(SyncSendResult.InvalidPacket, client.send(packet().copy(protocolVersion = 2), credentials))
        assertEquals(0, transport.calls)
    }

    @Test fun runnerKeepsLostResponsePendingAndReusesOperationId() = runTest {
        val db = inMemoryDatabase()
        try {
            val queue = db.syncQueueDao()
            val original = packet()
            queue.enqueue(original)
            val transport = Transport()
            val runner = SyncColumnDeleteRunner(queue, SyncColumnDeleteClient(transport))
            val credentials = SyncCredentials(account, "token")
            transport.failure = IllegalStateException("response lost")
            assertEquals(SyncSendResult.RetryLater, runner.sendOne(account, workspace, operation, credentials))
            assertEquals("pending", queue.forWorkspace(account, workspace).single().state)
            val firstBody = transport.body
            transport.failure = null
            assertEquals(SyncSendResult.Accepted, runner.sendOne(account, workspace, operation, credentials))
            assertEquals(firstBody, transport.body)
            val saved = queue.forWorkspace(account, workspace).single()
            assertEquals(operation, saved.operationId)
            assertEquals(original.payload, saved.payload)
            assertEquals("accepted", saved.state)
            assertEquals(SyncSendResult.InvalidPacket, runner.sendOne(account, workspace, operation, credentials))
            assertEquals(2, transport.calls)
        } finally { db.close() }
    }

    @Test fun runnerPreservesPendingOnUnconfirmedAndRecordsConflictWithoutLeakingToOtherProfile() = runTest {
        val db = inMemoryDatabase()
        try {
            val queue = db.syncQueueDao()
            queue.enqueue(packet())
            val transport = Transport()
            val runner = SyncColumnDeleteRunner(queue, SyncColumnDeleteClient(transport))
            val credentials = SyncCredentials(account, "token")
            assertEquals(SyncSendResult.InvalidPacket, runner.sendOne(account, workspace, operation,
                SyncCredentials("52000000-0000-4000-8000-000000000002", "token")))
            assertEquals(0, transport.calls)
            transport.response = SyncRpcResponse(400, "secret error")
            assertEquals(SyncSendResult.Unconfirmed, runner.sendOne(account, workspace, operation, credentials))
            assertEquals("pending", queue.forWorkspace(account, workspace).single().state)
            transport.response = SyncRpcResponse(200, "\"conflict\"")
            assertEquals(SyncSendResult.Conflict, runner.sendOne(account, workspace, operation, credentials))
            val saved = queue.forWorkspace(account, workspace).single()
            assertEquals("rejected", saved.state)
            assertEquals("OPERATION_CONFLICT", saved.failureCode)
            assertEquals(0, queue.forWorkspace("52000000-0000-4000-8000-000000000002", workspace).size)
        } finally { db.close() }
    }

    @Test fun httpsTransportRejectsUnsafeBaseUrls() {
        assertFailsWith<IllegalArgumentException> { HttpsSyncColumnDeleteTransport("http://example.com", "key") }
        assertFailsWith<IllegalArgumentException> { HttpsSyncColumnDeleteTransport("https://example.com/path", "key") }
        assertFailsWith<IllegalArgumentException> { HttpsSyncColumnDeleteTransport("https://user@example.com", "key") }
        HttpsSyncColumnDeleteTransport("https://example.com", "key")
    }
}
