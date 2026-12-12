package app.assister.data.board

import app.assister.core.database.dao.SyncQueueDao
import app.assister.core.database.entity.SyncQueueEntity
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal fun interface SyncRecurringInstanceTransport {
    suspend fun post(body: String, accessToken: String): SyncRpcResponse
}

internal sealed interface RecurringSendResult {
    data object Accepted : RecurringSendResult
    /** The queued local instance and its dependent edits must be reconciled separately. */
    data class Duplicate(val existingCardId: String) : RecurringSendResult
    data object Conflict : RecurringSendResult
    data object NeedsAuthentication : RecurringSendResult
    data object RetryLater : RecurringSendResult
    data object InvalidPacket : RecurringSendResult
    data object Unconfirmed : RecurringSendResult
}

/** Explicit invocation only. A successful response must identify this exact local instance. */
internal class SyncRecurringInstanceClient(private val transport: SyncRecurringInstanceTransport) {
    suspend fun send(packet: SyncQueueEntity, credentials: SyncCredentials): RecurringSendResult {
        if (credentials.accessToken.isBlank()) return RecurringSendResult.NeedsAuthentication
        val params = validate(packet, credentials.accountId) ?: return RecurringSendResult.InvalidPacket
        val response = try {
            transport.post(params.toString(), credentials.accessToken)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return RecurringSendResult.RetryLater
        }
        return when (response.status) {
            in 200..299 -> {
                val result = runCatching { Json.parseToJsonElement(response.body) as? JsonObject }.getOrNull()
                    ?: return RecurringSendResult.Unconfirmed
                when (result.string("status")) {
                    "accepted" -> if (result.keys == setOf("status", "card_id") &&
                        result.string("card_id") == (params["p_snapshot"] as JsonObject).string("id")) {
                        RecurringSendResult.Accepted
                    } else RecurringSendResult.Unconfirmed
                    "duplicate" -> {
                        val id = result.string("existing_card_id")
                        if (result.keys == setOf("status", "existing_card_id") && id != null && id.length in 1..512) {
                            RecurringSendResult.Duplicate(id)
                        } else RecurringSendResult.Unconfirmed
                    }
                    "conflict" -> if (result.keys == setOf("status")) RecurringSendResult.Conflict else RecurringSendResult.Unconfirmed
                    else -> RecurringSendResult.Unconfirmed
                }
            }
            401, 403 -> RecurringSendResult.NeedsAuthentication
            429, in 500..599 -> RecurringSendResult.RetryLater
            else -> RecurringSendResult.Unconfirmed
        }
    }

    private fun validate(packet: SyncQueueEntity, accountId: String): JsonObject? {
        if (packet.protocolVersion != 1 || packet.state != "pending" || packet.accountId != accountId ||
            !isUuid(accountId) || !isUuid(packet.workspaceId) || !isUuid(packet.operationId) ||
            packet.payload.encodeToByteArray().size > 9_437_184) return null
        val root = runCatching { Json.parseToJsonElement(packet.payload) as? JsonObject }.getOrNull() ?: return null
        if (root.keys != setOf("rpc", "params") || root.string("rpc") != "y01_create_recurring_instance") return null
        val params = root["params"] as? JsonObject ?: return null
        if (params.keys != setOf("p_workspace", "p_operation", "p_template", "p_week", "p_snapshot", "p_items") ||
            params.string("p_workspace") != packet.workspaceId || params.string("p_operation") != packet.operationId ||
            !validId(params.string("p_template"))) return null
        val week = runCatching { LocalDate.parse(params.string("p_week") ?: return null) }.getOrNull() ?: return null
        if (week.year !in 1..9999 || week.dayOfWeek.isoDayNumber != 1 || week.toString() != params.string("p_week")) return null
        val snapshot = params["p_snapshot"] as? JsonObject ?: return null
        val description = snapshot.string("description") ?: return null
        if (snapshot.keys != setOf("id", "column_id", "title", "description", "sort_key", "deadline", "deadline_time", "source", "created_at") ||
            !validId(snapshot.string("id")) || !validId(snapshot.string("column_id")) ||
            !validText(snapshot.string("title")) || !validText(snapshot.string("sort_key")) ||
            description.length > 20_000 || snapshot.string("source") !in setOf("manual", "voice")) return null
        val createdAt = snapshot["created_at"] as? JsonPrimitive ?: return null
        if (createdAt.isString || !createdAt.content.matches(Regex("[0-9]{1,18}"))) return null
        val deadline = snapshot["deadline"]
        val deadlineTime = snapshot["deadline_time"]
        if (deadline != JsonNull && snapshot.string("deadline") == null || deadlineTime != JsonNull && snapshot.string("deadline_time") == null ||
            deadline == JsonNull && deadlineTime != JsonNull) return null
        val items = params["p_items"] as? JsonArray ?: return null
        if (items.size > 10_000) return null
        val ids = mutableSetOf<String>()
        for (value in items) {
            val item = value as? JsonObject ?: return null
            val id = item.string("id")
            if (item.keys != setOf("id", "title", "sort_key") || !validId(id) || !ids.add(id!!) ||
                !validText(item.string("title")) || !validText(item.string("sort_key"))) return null
        }
        return params
    }

    private fun validId(value: String?) = value != null && value.length in 1..512
    private fun validText(value: String?) = value != null && value.isNotBlank() && value.length <= 20_000
    private fun isUuid(value: String) = runCatching { Uuid.parse(value).toString() == value }.getOrDefault(false)
    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}

/** Does not resolve duplicates or discard local changes. */
internal class SyncRecurringInstanceRunner(private val queue: SyncQueueDao, private val client: SyncRecurringInstanceClient) {
    suspend fun sendOne(accountId: String, workspaceId: String, operationId: String, credentials: SyncCredentials): RecurringSendResult {
        if (credentials.accountId != accountId) return RecurringSendResult.InvalidPacket
        val packet = queue.forWorkspace(accountId, workspaceId).firstOrNull { it.operationId == operationId && it.state == "pending" }
            ?: return RecurringSendResult.InvalidPacket
        return when (val result = client.send(packet, credentials)) {
            RecurringSendResult.Accepted -> if (queue.markAccepted(accountId, workspaceId, operationId) == 1) result else RecurringSendResult.Unconfirmed
            RecurringSendResult.Conflict -> if (queue.markRejected(accountId, workspaceId, operationId, "OPERATION_CONFLICT") == 1) result else RecurringSendResult.Unconfirmed
            else -> result
        }
    }
}
