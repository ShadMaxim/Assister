package app.assister.data.board

import app.assister.core.database.dao.SyncQueueDao
import app.assister.core.database.entity.SyncQueueEntity
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal fun interface SyncArchivedReturnTransport {
    suspend fun post(body: String, accessToken: String): SyncRpcResponse
}

internal sealed interface ArchivedReturnSendResult {
    data object Accepted : ArchivedReturnSendResult
    /** These outcomes require reconciliation; the local packet remains available. */
    data object AlreadyReturned : ArchivedReturnSendResult
    data object ArchiveChanged : ArchivedReturnSendResult
    data object ProjectArchived : ArchivedReturnSendResult
    data object Conflict : ArchivedReturnSendResult
    data object NeedsAuthentication : ArchivedReturnSendResult
    data object RetryLater : ArchivedReturnSendResult
    data object InvalidPacket : ArchivedReturnSendResult
    data object Unconfirmed : ArchivedReturnSendResult
}

internal class SyncArchivedReturnClient(private val transport: SyncArchivedReturnTransport) {
    suspend fun send(packet: SyncQueueEntity, credentials: SyncCredentials): ArchivedReturnSendResult {
        if (credentials.accessToken.isBlank()) return ArchivedReturnSendResult.NeedsAuthentication
        val params = validate(packet, credentials.accountId) ?: return ArchivedReturnSendResult.InvalidPacket
        val response = try {
            transport.post(params.toString(), credentials.accessToken)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return ArchivedReturnSendResult.RetryLater
        }
        return when (response.status) {
            in 200..299 -> when ((runCatching { Json.parseToJsonElement(response.body) }.getOrNull() as? JsonPrimitive)
                ?.takeIf { it.isString }?.contentOrNull) {
                "accepted" -> ArchivedReturnSendResult.Accepted
                "already_returned" -> ArchivedReturnSendResult.AlreadyReturned
                "archive_changed" -> ArchivedReturnSendResult.ArchiveChanged
                "project_archived" -> ArchivedReturnSendResult.ProjectArchived
                "conflict" -> ArchivedReturnSendResult.Conflict
                else -> ArchivedReturnSendResult.Unconfirmed
            }
            401, 403 -> ArchivedReturnSendResult.NeedsAuthentication
            429, in 500..599 -> ArchivedReturnSendResult.RetryLater
            else -> ArchivedReturnSendResult.Unconfirmed
        }
    }

    private fun validate(packet: SyncQueueEntity, accountId: String): JsonObject? {
        if (packet.protocolVersion != 1 || packet.state != "pending" || packet.accountId != accountId ||
            !isUuid(accountId) || !isUuid(packet.workspaceId) || !isUuid(packet.operationId) || packet.payload.length > 100_000) return null
        val root = runCatching { Json.parseToJsonElement(packet.payload) as? JsonObject }.getOrNull() ?: return null
        if (root.keys != setOf("rpc", "params") || root.string("rpc") != "y01_return_archived_card") return null
        val params = root["params"] as? JsonObject ?: return null
        if (params.keys != setOf("p_workspace", "p_operation", "p_card", "p_expected_week", "p_target", "p_sort_key") ||
            params.string("p_workspace") != packet.workspaceId || params.string("p_operation") != packet.operationId ||
            !validId(params.string("p_card"))) return null
        val target = params["p_target"]
        if (target != JsonNull && !validId(params.string("p_target"))) return null
        val key = params.string("p_sort_key") ?: return null
        if (key.isBlank() || key.length > 10_000) return null
        val expected = params.string("p_expected_week") ?: return null
        val week = runCatching { LocalDate.parse(expected) }.getOrNull() ?: return null
        if (week.year !in 1..9999 || week.dayOfWeek.isoDayNumber != 1 || week.toString() != expected) return null
        return params
    }

    private fun validId(value: String?) = value != null && value.length in 1..512
    private fun isUuid(value: String) = runCatching { Uuid.parse(value).toString() == value }.getOrDefault(false)
    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}

/** A refusal never confirms or discards the original local return. */
internal class SyncArchivedReturnRunner(private val queue: SyncQueueDao, private val client: SyncArchivedReturnClient) {
    suspend fun sendOne(accountId: String, workspaceId: String, operationId: String, credentials: SyncCredentials): ArchivedReturnSendResult {
        if (credentials.accountId != accountId) return ArchivedReturnSendResult.InvalidPacket
        val packet = queue.forWorkspace(accountId, workspaceId).firstOrNull { it.operationId == operationId && it.state == "pending" }
            ?: return ArchivedReturnSendResult.InvalidPacket
        return when (val result = client.send(packet, credentials)) {
            ArchivedReturnSendResult.Accepted -> if (queue.markAccepted(accountId, workspaceId, operationId) == 1) result else ArchivedReturnSendResult.Unconfirmed
            ArchivedReturnSendResult.Conflict -> if (queue.markRejected(accountId, workspaceId, operationId, "OPERATION_CONFLICT") == 1) result else ArchivedReturnSendResult.Unconfirmed
            else -> result
        }
    }
}
