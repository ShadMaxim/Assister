package app.assister.data.board

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun interface SnapshotPageTransport {
    suspend fun postSnapshot(body: String, accessToken: String): SyncRpcResponse
}

internal data class DownloadSnapshotRow(val id: String, val data: JsonObject, val deleteOperationId: String?)

internal sealed interface SnapshotReadResult {
    data class Page(val revision: Long, val rows: List<DownloadSnapshotRow>, val lastPage: Boolean) : SnapshotReadResult
    data class Failed(val failure: BoardDownloadResult.Failure) : SnapshotReadResult
    data object RevisionChanged : SnapshotReadResult
}

internal class SnapshotPageClient(private val transport: SnapshotPageTransport) {
    suspend fun read(
        profile: DownloadProfile,
        credentials: SyncCredentials,
        entity: DownloadEntity,
        expected: Long?,
        after: String?,
    ): SnapshotReadResult = readPage(profile, credentials, entity.wireName, expected, after)

    suspend fun readPage(
        profile: DownloadProfile, credentials: SyncCredentials, entity: String, expected: Long?, after: String?,
    ): SnapshotReadResult {
        if (credentials.accountId != profile.account || credentials.accessToken.isBlank()) {
            return SnapshotReadResult.Failed(BoardDownloadResult.Failure.NeedsAuthentication)
        }
        var limit = 200
        while (true) {
            val body = buildJsonObject {
                put("p_workspace", profile.workspace)
                put("p_revision", expected)
                put("p_entity_type", entity)
                put("p_after_id", after)
                put("p_limit", limit)
            }
            try {
                val response = transport.postSnapshot(body.toString(), credentials.accessToken)
                return parse(profile, entity, expected, after, limit, response)
            } catch (e: CancellationException) {
                throw e
            } catch (_: RevisionPageTooLarge) {
                if (limit == 1) return SnapshotReadResult.Failed(BoardDownloadResult.Failure.PayloadTooLarge)
                limit = (limit / 2).coerceAtLeast(1)
            } catch (_: SyncConnectionFailure) {
                return SnapshotReadResult.Failed(BoardDownloadResult.Failure.Offline)
            } catch (_: Exception) {
                return SnapshotReadResult.Failed(BoardDownloadResult.Failure.RetryLater)
            }
        }
    }

    private fun parse(
        profile: DownloadProfile,
        entity: String,
        expected: Long?,
        after: String?,
        limit: Int,
        response: SyncRpcResponse,
    ): SnapshotReadResult {
        return when (response.status) {
            401, 403 -> SnapshotReadResult.Failed(BoardDownloadResult.Failure.NeedsAuthentication)
            429, in 500..599 -> SnapshotReadResult.Failed(BoardDownloadResult.Failure.RetryLater)
            409 -> {
                val body = runCatching { downloadJson.decodeFromString<JsonObject>(response.body) }.getOrNull()
                if (body != null && runCatching { body.text("code") == "PT409" && body.text("message") == "snapshot_revision_changed" }.getOrDefault(false)) {
                    SnapshotReadResult.RevisionChanged
                } else SnapshotReadResult.Failed(BoardDownloadResult.Failure.InvalidResponse)
            }
            in 200..299 -> readRows(profile, entity, expected, after, limit, response.body)
            else -> SnapshotReadResult.Failed(BoardDownloadResult.Failure.InvalidResponse)
        }
    }

    private fun readRows(
        profile: DownloadProfile, entity: String, expected: Long?, after: String?, limit: Int, body: String,
    ): SnapshotReadResult = try {
        val page = downloadJson.decodeFromString<JsonObject>(body)
        require(page.number("version") == 1L && page.text("workspace_id") == profile.workspace)
        val revision = page.number("revision")
        require(revision >= 0)
        if (expected != null && revision != expected) {
            SnapshotReadResult.RevisionChanged
        } else {
            val values = page.arrayAt("rows")
            require(values.size <= limit)
            val rows = values.map { value ->
                val row = requireNotNull(value as? JsonObject)
                val id = row.text("id")
                require(id.isNotBlank() && id != after)
                val data = row.objectAt("data")
                require(data.text("id") == id)
                DownloadSnapshotRow(id, data, row.optionalText("delete_operation_id"))
            }
            require(rows.map { it.id }.toSet().size == rows.size)
            if (entity == DownloadEntity.WORKSPACE.wireName) require(rows.singleOrNull()?.id == profile.workspace)
            SnapshotReadResult.Page(revision, rows, entity == DownloadEntity.WORKSPACE.wireName || rows.size < limit)
        }
    } catch (_: IllegalArgumentException) {
        SnapshotReadResult.Failed(BoardDownloadResult.Failure.InvalidResponse)
    }
}
