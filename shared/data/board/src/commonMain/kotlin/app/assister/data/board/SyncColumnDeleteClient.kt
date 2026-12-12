package app.assister.data.board

import app.assister.core.database.entity.SyncQueueEntity
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.uuid.Uuid

/** A short-lived session value; do not log or persist the token. */
internal class SyncCredentials(val accountId: String, val accessToken: String) {
    override fun toString(): String = "SyncCredentials(credentials=[REDACTED])"
}

internal class SyncRpcResponse(val status: Int, val body: String) {
    override fun toString(): String = "SyncRpcResponse(status=$status, body=[REDACTED])"
}

internal fun interface SyncColumnDeleteTransport {
    suspend fun post(body: String, accessToken: String): SyncRpcResponse
}

/** No queue state is changed here. The caller must persist a confirmed outcome itself. */
internal sealed interface SyncSendResult {
    data object Accepted : SyncSendResult
    data object Conflict : SyncSendResult
    data object NeedsAuthentication : SyncSendResult
    data object RetryLater : SyncSendResult
    data object InvalidPacket : SyncSendResult
    data object Unconfirmed : SyncSendResult
}

/** Explicitly invoked only; this client never starts background synchronization. */
internal class SyncColumnDeleteClient(private val transport: SyncColumnDeleteTransport) {
    suspend fun send(packet: SyncQueueEntity, credentials: SyncCredentials): SyncSendResult {
        if (credentials.accessToken.isBlank()) return SyncSendResult.NeedsAuthentication
        val params = validate(packet, credentials.accountId) ?: return SyncSendResult.InvalidPacket
        val response = try {
            transport.post(params.toString(), credentials.accessToken)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return SyncSendResult.RetryLater
        }
        return when (response.status) {
            in 200..299 -> when ((runCatching { Json.parseToJsonElement(response.body) }.getOrNull() as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull) {
                "accepted" -> SyncSendResult.Accepted
                "conflict" -> SyncSendResult.Conflict
                else -> SyncSendResult.Unconfirmed
            }
            401, 403 -> SyncSendResult.NeedsAuthentication
            429, in 500..599 -> SyncSendResult.RetryLater
            else -> SyncSendResult.Unconfirmed
        }
    }

    private fun validate(packet: SyncQueueEntity, accountId: String): JsonObject? {
        if (packet.protocolVersion != 1 || packet.state != "pending" || packet.accountId != accountId || packet.payload.length > 1_000_000) return null
        if (!isUuid(accountId) || !isUuid(packet.workspaceId) || !isUuid(packet.operationId)) return null
        val root = runCatching { Json.parseToJsonElement(packet.payload) as? JsonObject }.getOrNull() ?: return null
        if (root.keys != setOf("rpc", "params") || root.string("rpc") != "y01_delete_column") return null
        val params = root["params"] as? JsonObject ?: return null
        if (params.keys != setOf("p_workspace", "p_operation", "p_column", "p_target", "p_moves")) return null
        if (params.string("p_workspace") != packet.workspaceId || params.string("p_operation") != packet.operationId) return null
        if (params.string("p_column").isNullOrEmpty() || params.string("p_target").isNullOrEmpty()) return null
        val moves = params["p_moves"] as? JsonArray ?: return null
        if (moves.size > 10_000) return null
        val ids = mutableSetOf<String>()
        for (value in moves) {
            val move = value as? JsonObject ?: return null
            if (move.keys != setOf("id", "sort_key")) return null
            val id = move.string("id") ?: return null
            val sort = move.string("sort_key") ?: return null
            if (id.isEmpty() || id.length > 512 || sort.isBlank() || sort.length > 10_000 || !ids.add(id)) return null
        }
        if (params.string("p_column")!!.length > 512 || params.string("p_target")!!.length > 512) return null
        return params
    }

    private fun isUuid(value: String): Boolean = runCatching { Uuid.parse(value).toString() == value }.getOrDefault(false)
    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}

/** One explicitly requested packet. No scheduling or implicit network access. */
internal class SyncColumnDeleteRunner(
    private val queue: app.assister.core.database.dao.SyncQueueDao,
    private val client: SyncColumnDeleteClient,
) {
    suspend fun sendOne(accountId: String, workspaceId: String, operationId: String, credentials: SyncCredentials): SyncSendResult {
        if (credentials.accountId != accountId) return SyncSendResult.InvalidPacket
        val packet = queue.forWorkspace(accountId, workspaceId).firstOrNull { it.operationId == operationId && it.state == "pending" }
            ?: return SyncSendResult.InvalidPacket
        val result = client.send(packet, credentials)
        return when (result) {
            SyncSendResult.Accepted -> if (queue.markAccepted(accountId, workspaceId, operationId) == 1) result else SyncSendResult.Unconfirmed
            SyncSendResult.Conflict -> if (queue.markRejected(accountId, workspaceId, operationId, "OPERATION_CONFLICT") == 1) result else SyncSendResult.Unconfirmed
            else -> result
        }
    }
}
