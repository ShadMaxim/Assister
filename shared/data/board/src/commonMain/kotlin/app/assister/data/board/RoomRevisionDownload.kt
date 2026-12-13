package app.assister.data.board

import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.SyncDownloadRow
import kotlin.time.Clock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject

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
        val deleted = entity != DownloadEntity.WORKSPACE && data.optionalLong("deleted_at") != null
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
        const val CURSOR = "sync.download_revision"
        private const val SNAPSHOT_ATTEMPT = "sync.snapshot_attempt"
    }
}
