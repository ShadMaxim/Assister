package app.assister.data.board

import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.SyncDownloadRow
import kotlin.time.Clock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal data class DownloadProfile(val account: String, val workspace: String)
internal class DownloadPositionChanged : IllegalStateException()

/** The committed cursor always describes the server rows and their projected board in this database. */
internal class RoomRevisionDownload(database: AssisterDatabase, private val clock: Clock) {
    private val dao = database.syncDownloadDao()
    private val board = database.boardDao()

    suspend fun cursor(profile: DownloadProfile): Long? {
        check(board.meta("sync.account") == profile.account && board.meta("sync.workspace") == profile.workspace)
        return board.meta(CURSOR)?.let { value -> checkNotNull(value.toLongOrNull()?.takeIf { it >= 0 }) }
    }

    suspend fun apply(profile: DownloadProfile, expected: Long, batch: RevisionPageResult) = dao.write {
        checkPosition(profile, expected)
        val projection = projection(profile)
        var current = expected
        for (group in batch.completeGroups) {
            for (event in group) {
                currentCoroutineContext().ensureActive()
                require(current < Long.MAX_VALUE && event.revision == current + 1)
                require(event.workspaceId == profile.workspace)
                val entity = DownloadEntity.fromWire(event.entityType)
                val row = when (event.action) {
                    "delete" -> {
                        require(entity != DownloadEntity.WORKSPACE && event.data == null)
                        val previous = dao.row(SyncDownloadRow.SERVER, entity.wireName, event.entityId)
                        SyncDownloadRow(SyncDownloadRow.SERVER, entity.wireName, event.entityId, previous?.data, true, event.operationId)
                    }
                    "upsert" -> row(SyncDownloadRow.SERVER, entity, event.entityId, requireNotNull(event.data), event.operationId)
                    else -> throw IllegalArgumentException("Invalid revision action")
                }
                projection.apply(row)
                dao.saveServerRow(row)
                current = event.revision
            }
        }
        require(current > expected && current == batch.completeCursor)
        finish(profile, projection, current)
    }

    suspend fun historyCursor(): Long = board.meta(HISTORY)?.toLong() ?: 0L

    suspend fun appendHistory(
        profile: DownloadProfile, revision: Long, after: Long, page: SnapshotReadResult.Page,
    ): Long {
        var position = after
        val rows = page.rows.map { row ->
            val number = row.id.toLong()
            require(number > position && number <= revision)
            position = number
            val data = row.data
            val operation = data.text("operation")
            require(operation.isNotBlank() && ':' !in operation)
            val kind = data.text("kind")
            require(kind == "card" || kind == "checklist_item")
            val card = data.text("card")
            require(card.isNotBlank() && data.text("object").isNotBlank())
            require(kind != "card" || data.text("object") == card)
            val changes = data.objectAt("changes")
            for (key in changes.keys) {
                val pair = changes.arrayAt(key)
                require(pair.size == 2 && pair.all { it is JsonPrimitive })
            }
            val at = data.number("at")
            OperationEntity(
                id = "history:$operation:$number",
                entityType = EntityType.CARD,
                entityId = card,
                action = OperationAction.SET,
                field = "server_history",
                value = data.toString(),
                createdAt = at,
                syncedAt = at,
            )
        }
        if (page.lastPage) position = revision
        dao.write {
            checkPosition(profile, revision)
            check(historyCursor() == after)
            dao.appendHistory(rows)
            board.upsertMeta(HISTORY, position.toString())
        }
        return position
    }

    suspend fun beginSnapshot(profile: DownloadProfile, expected: Long?, attempt: String) = dao.write {
        checkPosition(profile, expected)
        dao.clear(SyncDownloadRow.SNAPSHOT)
        board.upsertMeta(SNAPSHOT_ATTEMPT, attempt)
    }

    suspend fun stageSnapshot(
        profile: DownloadProfile,
        expected: Long?,
        attempt: String,
        entity: DownloadEntity,
        rows: List<DownloadSnapshotRow>,
    ) = dao.write {
        checkSnapshot(profile, expected, attempt)
        val staged = rows.map { row(SyncDownloadRow.SNAPSHOT, entity, it.id, it.data, it.deleteOperationId) }
        dao.stage(staged)
    }

    suspend fun installSnapshot(profile: DownloadProfile, expected: Long?, attempt: String, revision: Long) = dao.write {
        require(revision >= (expected ?: 0L))
        checkSnapshot(profile, expected, attempt)
        val workspace = dao.row(SyncDownloadRow.SNAPSHOT, DownloadEntity.WORKSPACE.wireName, profile.workspace)
        require(workspace != null && !workspace.isDeleted)
        dao.stageMissingServerRows()
        val projection = projection(profile)
        for (entity in DownloadEntity.entries) {
            var after: String? = null
            while (true) {
                val rows = dao.rows(SyncDownloadRow.SNAPSHOT, entity.wireName, after, limit = 100)
                if (rows.isEmpty()) break
                for (row in rows) {
                    currentCoroutineContext().ensureActive()
                    projection.apply(row)
                }
                after = rows.last().entityId
            }
        }
        dao.clear(SyncDownloadRow.SERVER)
        dao.promoteSnapshot()
        finish(profile, projection, revision)
        board.saveMetas(mapOf(SNAPSHOT_ATTEMPT to null), emptyList())
    }

    private fun row(source: String, entity: DownloadEntity, id: String, data: JsonObject, operation: String?): SyncDownloadRow {
        require(id.isNotBlank() && data.text("id") == id && "owner_id" !in data && "workspace_id" !in data)
        val deleted = entity != DownloadEntity.WORKSPACE && entity != DownloadEntity.CLOSED_WEEK && data.optionalLong("deleted_at") != null
        return SyncDownloadRow(source, entity.wireName, id, data.toString(), deleted, operation)
    }

    private suspend fun finish(profile: DownloadProfile, projection: DownloadProjection, revision: Long) {
        PendingDownloadEdits(dao, projection, profile.account, profile.workspace).replay()
        projection.refreshSearch()
        currentCoroutineContext().ensureActive()
        board.upsertMeta(CURSOR, revision.toString())
    }

    private fun projection(profile: DownloadProfile): DownloadProjection =
        DownloadProjection(dao, board, profile.workspace, clock.now().toEpochMilliseconds())

    private suspend fun checkPosition(profile: DownloadProfile, expected: Long?) {
        if (cursor(profile) != expected) throw DownloadPositionChanged()
    }

    private suspend fun checkSnapshot(profile: DownloadProfile, expected: Long?, attempt: String) {
        checkPosition(profile, expected)
        if (board.meta(SNAPSHOT_ATTEMPT) != attempt) throw DownloadPositionChanged()
    }

    companion object {
        private const val HISTORY = "sync.history_revision"
        const val CURSOR = "sync.download_revision"
        private const val SNAPSHOT_ATTEMPT = "sync.snapshot_attempt"
    }
}
