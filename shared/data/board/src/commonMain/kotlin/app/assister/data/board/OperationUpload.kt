package app.assister.data.board

import app.assister.core.database.CardConflictEntity
import app.assister.core.database.entity.SyncQueueEntity
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*

class SyncConnectionFailure : Exception()

fun interface OperationTransport {
    suspend fun postRpc(rpc: String, body: String, accessToken: String): SyncRpcResponse
}

// Only public v1 RPCs and their exact argument sets may leave the profile.
private val signatures = mapOf(
    IMPORT_RPC to setOf("p_workspace", "p_operation", "p_snapshot"),
    "y01_set_card_text" to setOf("p_workspace", "p_operation", "p_card", "p_field", "p_value"),
    "y01_create_project" to setOf("p_workspace", "p_operation", "p_id", "p_name", "p_sort", "p_color", "p_pinned", "p_created", "p_columns"),
    "y01_create_card" to setOf("p_workspace", "p_operation", "p_card", "p_column", "p_title", "p_sort", "p_source", "p_created", "p_date", "p_time"),
    "y01_set_project_archive" to setOf("p_workspace", "p_operation", "p_project", "p_archived_at"),
    "y01_create_column" to setOf("p_workspace", "p_operation", "p_id", "p_project", "p_title", "p_sort", "p_created"),
    "y01_create_comment" to setOf("p_workspace", "p_operation", "p_id", "p_card", "p_text", "p_created"),
    "y01_set_card_status" to setOf("p_workspace", "p_operation", "p_card", "p_done", "p_done_at"),
    "y01_set_card_deadline" to setOf("p_workspace", "p_operation", "p_card", "p_date", "p_time"),
    "y01_move_card" to setOf("p_workspace", "p_operation", "p_card", "p_column", "p_sort"),
    "y01_move_inbox_card" to setOf("p_workspace", "p_operation", "p_card", "p_column", "p_sort", "p_change_deadline", "p_date", "p_time"),
    "y01_set_project_field" to setOf("p_workspace", "p_operation", "p_project", "p_field", "p_value"),
    "y01_set_column_field" to setOf("p_workspace", "p_operation", "p_column", "p_field", "p_value"),
    "y01_delete_column" to setOf("p_workspace", "p_operation", "p_column", "p_target", "p_moves"),
    "y01_delete_card" to setOf("p_workspace", "p_operation", "p_card"),
    "y01_delete_project" to setOf("p_workspace", "p_operation", "p_project"),
    "y01_checklist" to setOf("p_workspace", "p_operation", "p_item", "p_action", "p_payload"),
    "y01_card_link" to setOf("p_workspace", "p_operation", "p_link", "p_action", "p_payload"),
    "y01_assign_label" to setOf("p_workspace", "p_operation", "p_card", "p_label", "p_link", "p_assigned"),
    "y01_create_and_assign_label" to setOf("p_workspace", "p_operation", "p_card", "p_label", "p_link", "p_name", "p_normalized", "p_created"),
    "y01_set_card_recurrence" to setOf("p_workspace", "p_operation", "p_card", "p_enabled"),
    "y01_create_recurring_instance" to setOf("p_workspace", "p_operation", "p_template", "p_week", "p_snapshot", "p_items"),
    "y01_return_archived_card" to setOf("p_workspace", "p_operation", "p_card", "p_expected_week", "p_target", "p_sort_key"),
    "y01_restore_deleted_card" to setOf("p_workspace", "p_operation", "p_card", "p_delete_operation"),
    "y01_set_account_time_zone" to setOf("p_workspace", "p_operation", "p_current", "p_pending", "p_pending_from"),
)

internal sealed interface UploadResult {
    data object Accepted : UploadResult
    data object Deferred : UploadResult
    class RecurringDuplicate(
        val existingId: String,
        val template: String,
        val week: String,
        val localIds: Set<String>,
    ) : UploadResult
    class ClosedWeek(val row: CardConflictEntity) : UploadResult
    class Deleted(val row: CardConflictEntity) : UploadResult
    class Rejected(val code: String) : UploadResult
    class Stop(val failure: BoardDownloadResult.Failure) : UploadResult
}

internal class OperationUpload(private val packet: SyncQueueEntity) {
    private val envelope = Json.decodeFromString<JsonObject>(packet.payload)
    val rpc = envelope.text("rpc")
    val isImport: Boolean get() = rpc == IMPORT_RPC
    val params = envelope.objectAt("params")

    init {
        val keys = requireNotNull(signatures[rpc])
        val weekly = rpc in setOf("y01_move_card", "y01_move_inbox_card") && "p_week" in params
        require(packet.protocolVersion == 1 && params.keys == if (weekly) keys + "p_week" else keys)
        require(params.text("p_workspace") == packet.workspaceId && params.text("p_operation") == packet.operationId)
        require(kotlin.uuid.Uuid.parse(packet.operationId).toString() == packet.operationId)
    }

    // References to a parent block this operation, but a failed child does not block its siblings.
    val targets = buildSet {
        fun addParam(key: String) {
            if (key in params) params.optionalText(key)?.let { add(it) }
        }
        when (rpc) {
            "y01_set_account_time_zone" -> addParam("p_workspace")
            "y01_create_recurring_instance" -> add(params.objectAt("p_snapshot").text("id"))
            "y01_create_and_assign_label" -> {
                addParam("p_label")
                addParam("p_link")
            }
            else -> listOf("p_id", "p_item", "p_link", "p_card", "p_column", "p_project")
                .firstOrNull { it in params }?.let { addParam(it) }
        }
        for (key in listOf("p_columns", "p_moves", "p_items")) {
            if (key in params) params.arrayAt(key).forEach { add(it.jsonObject.text("id")) }
        }
    }

    val references: Set<String> = buildSet {
        addAll(targets)
        for (key in listOf("p_project", "p_column", "p_target", "p_card", "p_label", "p_template")) {
            if (key in params) params.optionalText(key)?.let { add(it) }
        }
        if (rpc == "y01_create_recurring_instance") add(params.objectAt("p_snapshot").text("column_id"))
        (params["p_payload"] as? JsonObject)?.get("card_id")?.jsonPrimitive?.contentOrNull?.let { add(it) }
    }

    fun blockedBy(blocked: Set<String>): Boolean = references.any(blocked::contains)

    suspend fun send(transport: OperationTransport, token: String): UploadResult {
        val response = try {
            transport.postRpc(rpc, params.toString(), token)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SyncConnectionFailure) {
            return UploadResult.Stop(BoardDownloadResult.Failure.Offline)
        } catch (_: Exception) {
            return UploadResult.Stop(BoardDownloadResult.Failure.RetryLater)
        }
        val value = runCatching { Json.parseToJsonElement(response.body) }.getOrNull()
        val obj = value as? JsonObject
        fun field(key: String) = (obj?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        val invalid = UploadResult.Stop(BoardDownloadResult.Failure.InvalidResponse)
        when (response.status) {
            401, 403 -> return UploadResult.Stop(BoardDownloadResult.Failure.NeedsAuthentication)
            413 -> return UploadResult.Rejected("payload_too_large")
            408, 429 -> return UploadResult.Stop(BoardDownloadResult.Failure.RetryLater)
            !in 200..299 -> return when (field("code")) {
                "P0002" -> UploadResult.Deferred
                "22023", "22007", "22008", "22P02", "23514" -> UploadResult.Rejected("invalid_operation")
                "54000" -> UploadResult.Rejected("payload_too_large")
                "23505" -> UploadResult.Rejected("conflict")
                else -> if (response.status in 500..599) UploadResult.Stop(BoardDownloadResult.Failure.RetryLater) else invalid
            }
        }
        val structured = rpc in setOf("y01_assign_label", "y01_create_and_assign_label", "y01_create_recurring_instance")
        // Text RPCs replay the JSON receipt as a string, label/recurrence RPCs as an object.
        val receipt = if (structured) obj else (value as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.startsWith("{") }?.let { runCatching { Json.decodeFromString<JsonObject>(it) }.getOrNull() }
        if (receipt?.get("status") == JsonPrimitive("week_closed")) {
            return try {
                val target = receipt.text("target_week")
                val suggested = receipt.text("suggested_week")
                require(params.text("p_week") == target && params.text("p_card") == receipt.text("card_id"))
                require(kotlinx.datetime.LocalDate.parse(target) < kotlinx.datetime.LocalDate.parse(suggested))
                UploadResult.ClosedWeek(CardConflictEntity(
                    operationId = packet.operationId,
                    account = packet.accountId,
                    workspace = packet.workspaceId,
                    cardId = params.text("p_card"),
                    title = receipt.text("title"),
                    columnId = receipt.text("column_id"),
                    deletedAt = 0,
                    proposed = null,
                    isTitle = false,
                    targetWeek = target,
                    suggestedWeek = suggested,
                ))
            } catch (_: Exception) {
                invalid
            }
        }
        if (receipt?.get("status") == JsonPrimitive("card_deleted")) {
            return try {
                val id = receipt.text("card_id")
                val payload = params["p_payload"] as? JsonObject
                val expected = params["p_card"] ?: params["p_template"] ?: payload?.get("card_id")
                if (expected != null && expected != JsonPrimitive(id)) return invalid
                val proposed = when (rpc) {
                    "y01_set_card_text" -> params.text("p_value")
                    "y01_create_comment" -> params.text("p_text")
                    "y01_checklist" -> when (params.text("p_action")) {
                        "create" -> params.objectAt("p_payload").text("title")
                        "title" -> params.objectAt("p_payload").text("value")
                        else -> null
                    }
                    else -> null
                }
                UploadResult.Deleted(CardConflictEntity(
                    operationId = packet.operationId,
                    account = packet.accountId,
                    workspace = packet.workspaceId,
                    cardId = id,
                    title = receipt.text("title"),
                    columnId = receipt.optionalText("column_id"),
                    deletedAt = requireNotNull(receipt.optionalLong("deleted_at")),
                    proposed = proposed,
                    isTitle = params["p_field"] == JsonPrimitive("title"),
                ))
            } catch (_: Exception) {
                invalid
            }
        }
        val status = if (structured) field("status") else (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        return when (status) {
            "accepted" -> when {
                rpc == "y01_create_recurring_instance" && field("card_id") != params.objectAt("p_snapshot").text("id") -> invalid
                rpc == "y01_create_and_assign_label" && field("label_id").isNullOrBlank() -> invalid
                rpc.endsWith("assign_label") && field("link_id").isNullOrBlank() -> invalid
                else -> UploadResult.Accepted
            }
            "duplicate" -> {
                val id = field("existing_card_id")
                if (rpc != "y01_create_recurring_instance" || id.isNullOrBlank() || id.length > 512 ||
                    obj?.keys != setOf("status", "existing_card_id") || id in targets
                ) return invalid
                UploadResult.RecurringDuplicate(id, params.text("p_template"), params.text("p_week"), targets)
            }
            "already_returned" -> if (rpc == "y01_return_archived_card") UploadResult.Rejected(status) else invalid
            "already_restored" -> if (rpc == "y01_restore_deleted_card") UploadResult.Accepted else invalid
            "conflict", "archive_changed", "project_archived", "unavailable" -> UploadResult.Rejected(status)
            else -> invalid
        }
    }
}
