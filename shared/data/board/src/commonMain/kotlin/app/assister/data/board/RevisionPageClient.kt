package app.assister.data.board

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal class RevisionPageTooLarge : Exception()

internal fun interface RevisionPageTransport {
    suspend fun post(body: String, accessToken: String): SyncRpcResponse
}

internal sealed interface RevisionReadResult {
    class Page(val result: RevisionPageResult) : RevisionReadResult
    data object NeedsAuthentication : RevisionReadResult
    data object RetryLater : RevisionReadResult
    data object Offline : RevisionReadResult
    data object InvalidResponse : RevisionReadResult
    data object EventTooLarge : RevisionReadResult
    data object GroupTooLarge : RevisionReadResult
    data object CursorExpired : RevisionReadResult
    data object CursorAhead : RevisionReadResult
    data object RevisionGap : RevisionReadResult
    data object AwaitingCommit : RevisionReadResult
}

/** Explicit invocation only. The caller owns the assembler and commits only complete groups. */
internal class RevisionPageClient(private val transport: RevisionPageTransport) {
    suspend fun read(accountId: String, credentials: SyncCredentials, after: Long, limit: Int, assembler: RevisionGroupAssembler): RevisionReadResult =
        assembler.readMutex.withLock { readLocked(accountId, credentials, after, limit, assembler) }

    private suspend fun readLocked(accountId: String, credentials: SyncCredentials, after: Long, limit: Int, assembler: RevisionGroupAssembler): RevisionReadResult {
        if (credentials.accountId != accountId || credentials.accessToken.isBlank() || !assembler.bindAccount(accountId)) return RevisionReadResult.NeedsAuthentication
        if (assembler.awaitingCommit) return RevisionReadResult.AwaitingCommit
        if (after < 0 || after != assembler.nextReadCursor || limit !in 1..200) return RevisionReadResult.InvalidResponse
        var pageLimit = limit
        lateinit var response: SyncRpcResponse
        while (true) {
            val request = buildJsonObject { put("p_after", after); put("p_limit", pageLimit) }.toString()
            try {
                response = transport.post(request, credentials.accessToken)
                break
            } catch (e: CancellationException) {
                throw e
            } catch (_: RevisionPageTooLarge) {
                if (pageLimit == 1) return RevisionReadResult.EventTooLarge
                pageLimit = (pageLimit / 2).coerceAtLeast(1)
            } catch (_: SyncConnectionFailure) {
                return RevisionReadResult.Offline
            } catch (_: Exception) {
                return RevisionReadResult.RetryLater
            }
        }
        when (response.status) {
            401, 403 -> return RevisionReadResult.NeedsAuthentication
            409, 410 -> return cursorError(response)
            429, in 500..599 -> return RevisionReadResult.RetryLater
            !in 200..299 -> return RevisionReadResult.InvalidResponse
        }
        val events = try {
            val rows = Json.parseToJsonElement(response.body) as? JsonArray ?: return RevisionReadResult.InvalidResponse
            require(rows.size <= pageLimit)
            rows.map { value ->
                val row = value as? JsonObject ?: error("invalid row")
                fun string(key: String) = (row[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: error("invalid string")
                fun number(key: String) = (row[key] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: error("invalid number")
                fun int(key: String) = (row[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: error("invalid integer")
                val data = when (val item = row["data"]) { is JsonObject -> item; JsonNull -> null; else -> error("invalid data") }
                RevisionEvent(number("revision"), string("workspace_id"), string("operation_id"), int("event_index"), int("event_count"), string("entity_type"), string("entity_id"), string("action"), data)
            }
        } catch (_: Exception) { return RevisionReadResult.InvalidResponse }
        if (events.isNotEmpty() && (after == Long.MAX_VALUE || events.first().revision != after + 1)) return RevisionReadResult.InvalidResponse
        return try { RevisionReadResult.Page(assembler.accept(events)) }
        catch (_: RevisionGroupTooLarge) { RevisionReadResult.GroupTooLarge }
        catch (_: IllegalArgumentException) { RevisionReadResult.InvalidResponse }
    }

    private fun cursorError(response: SyncRpcResponse): RevisionReadResult {
        val body = runCatching { Json.parseToJsonElement(response.body) as? JsonObject }.getOrNull()
            ?: return RevisionReadResult.InvalidResponse
        fun string(key: String) = (body[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        val code = string("code")
        val message = string("message")
        return when {
            response.status == 410 && code == "PT410" && message == "revision_cursor_expired" -> RevisionReadResult.CursorExpired
            response.status == 409 && code == "PT409" && message == "revision_cursor_ahead" -> RevisionReadResult.CursorAhead
            response.status == 409 && code == "PT409" && message == "revision_gap" -> RevisionReadResult.RevisionGap
            else -> RevisionReadResult.InvalidResponse
        }
    }
}
