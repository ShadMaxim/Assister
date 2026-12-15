package app.assister.data.board

import app.assister.core.auth.AccountSyncAccess
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.SyncDownloadRow
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SyncRejection(val operationId: String, val code: String)

/** Accepted counts only durable acknowledgements. Rejected and pending are profile totals. */
data class SyncReport(
    val accepted: Int = 0,
    val rejected: Int = 0,
    val pending: Int = 0,
    val revision: Long? = null,
    val failure: BoardDownloadResult.Failure? = null,
    val busy: Boolean = false,
    val limitReached: Boolean = false,
    val deferred: Int = 0,
    val retryUnavailable: Boolean = false,
    val firstRejections: List<SyncRejection> = emptyList(),
)

class ProfileSyncCoordinator internal constructor(
    private val profile: DatabaseProfile,
    private val database: AssisterDatabase,
    private val clock: Clock,
    private val download: ProfileRevisionDownload,
    private val access: AccountSyncAccess,
    private val transport: OperationTransport,
    private val signals: RevisionSignals = RevisionSignals { _, _ -> kotlinx.coroutines.flow.emptyFlow() },
) {
    private val sessionLock = Mutex()

    // All repositories in the graph share one coordinator, including manual retries.
    internal suspend fun <T> serialized(action: suspend () -> T): T = sessionLock.withLock { action() }

    private val queue = database.syncQueueDao()
    private val store = RoomRevisionDownload(database, clock)

    internal fun signalsFor(account: String) = signals.listen(account, access)

    internal suspend fun changed(account: String, cursor: Long): Boolean {
        val token = access.tokenFor(account) ?: return true
        val probe = RevisionPageClient { body, key -> transport.postRpc("y02_read_changes", body, key) }
        val result = probe.read(account, SyncCredentials(account, token), cursor, 1, RevisionGroupAssembler(cursor))
        // Expired cursors and errors also go through normal recovery and diagnostics.
        return result !is RevisionReadResult.Page || result.result.readCursor != cursor
    }

    suspend fun synchronize(): SyncReport = start(null)

    suspend fun retry(operationId: String): SyncReport = start(operationId)

    private suspend fun start(retryId: String?) = download.exclusive { pull ->
        try {
            val session = BoardQueue(database.boardDao(), profile).compound { scope ->
                scope?.takeUnless { it.second == "unresolved" }?.let { (account, workspace) ->
                    Session(DownloadProfile(account, workspace), queue.boundary(account, workspace))
                }
            }
            if (session == null) {
                SyncReport(failure = BoardDownloadResult.Failure.ProfileUnavailable)
            } else {
                session.run(retryId, pull)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SyncReport(failure = BoardDownloadResult.Failure.LocalStorage)
        }
    }

    private inner class Session(private val owner: DownloadProfile, private val end: Long) {
        private val account = owner.account
        private val workspace = owner.workspace
        private val confirmed = mutableListOf<String>()
        private val targets = mutableSetOf<String>()
        private val blocked = mutableSetOf<String>()
        private val duplicates = mutableMapOf<String, UploadResult.RecurringDuplicate>()
        private var deferred = 0
        private var limited = false

        suspend fun run(retryId: String?, pull: suspend () -> BoardDownloadResult): SyncReport {
            if (access.tokenFor(account).isNullOrBlank()) return report(BoardDownloadResult.Failure.NeedsAuthentication)
            if (retryId != null && queue.retryRejected(account, workspace, retryId) != 1) {
                return report().copy(retryUnavailable = true)
            }
            val initial = pull()
            if (initial is BoardDownloadResult.Failure) return report(initial)
            upload(retryId)?.let { return report(it) }
            val final = pull()
            if (final is BoardDownloadResult.Failure) return report(final)
            val revision = (final as BoardDownloadResult.UpToDate).revision
            if (confirmed.isNotEmpty() || duplicates.isNotEmpty()) commit(revision)
            return report().copy(accepted = confirmed.size)
        }

        private suspend fun upload(retryId: String?): BoardDownloadResult.Failure? {
            var after = 0L
            var sent = 0
            while (after < end) {
                val batch = queue.outstanding(account, workspace, after, end)
                if (batch.isEmpty()) break
                for (packet in batch) {
                    currentCoroutineContext().ensureActive()
                    after = packet.sequence
                    if (packet.failureCode == "card_deleted" || packet.failureCode == "week_closed") continue
                    val operation = try {
                        OperationUpload(packet)
                    } catch (_: IllegalArgumentException) {
                        return BoardDownloadResult.Failure.InvalidResponse
                    }
                    // Retrying an unrelated edit is not consent to send a staged import.
                    if (operation.isImport && retryId != null && packet.operationId != retryId) continue
                    if (packet.state == "rejected" || operation.blockedBy(blocked)) {
                        if (packet.state == "pending") deferred++
                        blocked.addAll(operation.targets)
                        continue
                    }
                    if (sent == 500) {
                        limited = true
                        return null
                    }
                    val token = access.tokenFor(account)?.takeIf { it.isNotBlank() }
                        ?: return BoardDownloadResult.Failure.NeedsAuthentication
                    sent++
                    val result = operation.send(transport, token)
                    currentCoroutineContext().ensureActive()
                    when (result) {
                        UploadResult.Accepted -> {
                            confirmed.add(packet.operationId)
                            targets.addAll(operation.targets)
                        }
                        is UploadResult.RecurringDuplicate -> {
                            duplicates[packet.operationId] = result
                            blocked.addAll(operation.targets)
                            deferred++
                        }
                        UploadResult.Deferred -> {
                            blocked.addAll(operation.targets)
                            deferred++
                        }
                        is UploadResult.ClosedWeek -> {
                            // A refusal produces no revision. Remove the optimistic move even if the next pull fails.
                            val dao = database.syncDownloadDao()
                            dao.write {
                                queue.rejectWeek(result.row)
                                val projection = DownloadProjection(dao, database.boardDao(), workspace, clock.now().toEpochMilliseconds())
                                for (row in dao.confirmedRows(DownloadEntity.CARD.wireName, listOf(result.row.cardId))) {
                                    projection.apply(row)
                                }
                                PendingDownloadEdits(dao, projection, account, workspace).replay()
                                projection.refreshSearch()
                            }
                        }
                        is UploadResult.Deleted -> queue.rejectDeleted(result.row)
                        is UploadResult.Rejected -> {
                            check(queue.markRejected(account, workspace, packet.operationId, result.code) == 1)
                            blocked.addAll(operation.targets)
                        }
                        is UploadResult.Stop -> return result.failure
                    }
                }
            }
            return null
        }

        // Recheck inside the commit transaction: edits may have arrived after the upload boundary.
        private suspend fun confirmDuplicates() {
            if (duplicates.isEmpty()) return
            val dao = database.syncDownloadDao()
            val owners = mutableMapOf<String, String>()
            for ((id, candidate) in duplicates) {
                val row = dao.row(SyncDownloadRow.SERVER, DownloadEntity.CARD.wireName, candidate.existingId) ?: continue
                val data = row.data ?: continue
                if (row.isDeleted) continue
                val card = downloadJson.decodeFromString<CardEntity>(data)
                if (card.id != candidate.existingId || card.deletedAt != null ||
                    card.recurrenceId != candidate.template || card.recurrenceWeekStart != candidate.week
                ) continue
                for (target in candidate.localIds) owners[target] = id
            }
            if (owners.isEmpty()) return
            val safe = owners.values.toMutableSet()
            var after = 0L
            while (safe.isNotEmpty()) {
                val batch = queue.outstanding(account, workspace, after, Long.MAX_VALUE)
                if (batch.isEmpty()) break
                for (packet in batch) {
                    val references = try {
                        OperationUpload(packet).references
                    } catch (_: IllegalArgumentException) {
                        // An unknown packet may reference a local card or one of its checklist items.
                        return
                    }
                    for (reference in references) {
                        val parent = owners[reference] ?: continue
                        if (parent != packet.operationId) safe.remove(parent)
                    }
                }
                after = batch.last().sequence
            }
            confirmed.addAll(safe)
            deferred -= safe.size
        }

        // A crash before this transaction leaves the original UUIDs available for receipt replay.
        private suspend fun commit(revision: Long) {
            val dao = database.syncDownloadDao()
            dao.write {
                check(store.cursor(owner) == revision)
                confirmDuplicates()
                if (confirmed.isEmpty()) return@write
                for (id in confirmed) {
                    check(queue.markAccepted(account, workspace, id) == 1)
                    queue.forgetPacketHistory(id)
                }
                val projection = DownloadProjection(dao, database.boardDao(), workspace, clock.now().toEpochMilliseconds())
                // A lost response may have let the first pull read and overlay an already committed edit.
                val board = database.boardDao()
                if (board.meta(IMPORT_KEY) in confirmed) board.upsertMeta(IMPORT_KEY, "accepted")
                val chunks = targets.chunked(100)
                for (entity in DownloadEntity.entries) {
                    for (ids in chunks) {
                        currentCoroutineContext().ensureActive()
                        for (row in dao.confirmedRows(entity.wireName, ids)) projection.apply(row)
                    }
                }
                PendingDownloadEdits(dao, projection, account, workspace).replay()
                projection.refreshSearch()
                currentCoroutineContext().ensureActive()
            }
        }

        private suspend fun report(failure: BoardDownloadResult.Failure? = null) = SyncReport(
            firstRejections = queue.firstFailures(account, workspace).map { SyncRejection(it.operationId, it.code ?: "unknown") },
            rejected = queue.countState(account, workspace, "rejected"),
            pending = queue.countState(account, workspace, "pending"),
            revision = store.cursor(owner),
            failure = failure,
            limitReached = limited,
            deferred = deferred,
        )
    }
}
