@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.assister.data.board

import app.assister.core.auth.AccountSyncAccess
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface BoardDownloadResult {
    data class UpToDate(val revision: Long) : BoardDownloadResult

    enum class Failure : BoardDownloadResult {
        ProfileUnavailable,
        NeedsAuthentication,
        RetryLater,
        Offline,
        InvalidResponse,
        PayloadTooLarge,
        CursorAhead,
        RevisionGap,
        LocalStorage,
    }
}

/** An explicit, profile-scoped download. The caller decides when to run it. */
class ProfileRevisionDownload internal constructor(
    private val profile: DatabaseProfile,
    database: AssisterDatabase,
    clock: Clock,
    private val dispatchers: AppDispatchers,
    private val access: AccountSyncAccess,
    private val revisions: RevisionPageClient,
    private val snapshots: SnapshotPageClient,
) {
    private val queue = BoardQueue(database.boardDao(), profile)
    private val store = RoomRevisionDownload(database, clock)
    private val mutex = Mutex()

    suspend fun download(): BoardDownloadResult = inProfile { mutex.withLock { runDownload() } }

    internal suspend fun <T> inProfile(action: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        val job = dispatchers.profileJob
        if (job == null) return withContext(dispatchers.io) { action() }
        // The graph host waits for this child before it closes the profile database.
        val request = CoroutineScope(dispatchers.io + job).async { action() }
        return try {
            request.await()
        } finally {
            withContext(NonCancellable) { request.cancelAndJoin() }
        }
    }

    internal suspend fun exclusive(action: suspend (suspend () -> BoardDownloadResult) -> SyncReport): SyncReport =
        inProfile {
            if (!mutex.tryLock()) return@inProfile SyncReport(busy = true)
            try {
                action(::runDownload)
            } finally {
                mutex.unlock()
            }
        }

    private suspend fun runDownload(): BoardDownloadResult {
        val cloud = profile as? DatabaseProfile.Cloud ?: return BoardDownloadResult.Failure.ProfileUnavailable
        return try {
            val account = Uuid.parse(cloud.accountId).toString()
            val token = access.tokenFor(account) ?: return BoardDownloadResult.Failure.NeedsAuthentication
            val (_, workspace) = checkNotNull(queue.compound { it })
            if (workspace == "unresolved") return BoardDownloadResult.Failure.ProfileUnavailable
            val confirmed = DownloadProfile(account, workspace)
            load(confirmed, SyncCredentials(account, token))
        } catch (e: CancellationException) {
            throw e
        } catch (_: DownloadPositionChanged) {
            BoardDownloadResult.Failure.RetryLater
        } catch (_: IllegalArgumentException) {
            BoardDownloadResult.Failure.InvalidResponse
        } catch (_: Exception) {
            BoardDownloadResult.Failure.LocalStorage
        }
    }

    private suspend fun load(profile: DownloadProfile, credentials: SyncCredentials): BoardDownloadResult {
        var committed = store.cursor(profile)
        var usedSnapshot = false
        if (committed == null) {
            val initial = snapshot(profile, credentials, committed)
            if (initial !is BoardDownloadResult.UpToDate) return initial
            committed = initial.revision
            usedSnapshot = true
        }
        var cursor: Long = committed
        var assembler = RevisionGroupAssembler(cursor)
        while (true) {
            currentCoroutineContext().ensureActive()
            val requested = assembler.nextReadCursor
            when (val page = revisions.read(profile.account, credentials, requested, 200, assembler)) {
                is RevisionReadResult.Page -> {
                    val batch = page.result
                    if (batch.completeGroups.isNotEmpty()) {
                        store.apply(profile, cursor, batch)
                        cursor = batch.completeCursor
                        check(assembler.acknowledgeCommitted(cursor))
                    } else if (batch.readCursor == requested) {
                        return if (requested == cursor) loadHistory(profile, credentials, cursor)
                        else BoardDownloadResult.Failure.InvalidResponse
                    }
                }
                RevisionReadResult.CursorExpired -> {
                    if (usedSnapshot) return BoardDownloadResult.Failure.RetryLater
                    val refreshed = snapshot(profile, credentials, cursor)
                    if (refreshed !is BoardDownloadResult.UpToDate) return refreshed
                    cursor = refreshed.revision
                    assembler = RevisionGroupAssembler(cursor)
                    usedSnapshot = true
                }
                RevisionReadResult.CursorAhead -> return BoardDownloadResult.Failure.CursorAhead
                RevisionReadResult.RevisionGap -> return BoardDownloadResult.Failure.RevisionGap
                RevisionReadResult.NeedsAuthentication -> return BoardDownloadResult.Failure.NeedsAuthentication
                RevisionReadResult.RetryLater -> return BoardDownloadResult.Failure.RetryLater
                RevisionReadResult.Offline -> return BoardDownloadResult.Failure.Offline
                RevisionReadResult.GroupTooLarge, RevisionReadResult.EventTooLarge -> return BoardDownloadResult.Failure.PayloadTooLarge
                RevisionReadResult.AwaitingCommit, RevisionReadResult.InvalidResponse -> return BoardDownloadResult.Failure.InvalidResponse
            }
        }
    }

    // A separate cursor lets upgraded profiles backfill history and resume a failed page.
    private suspend fun loadHistory(
        profile: DownloadProfile, credentials: SyncCredentials, revision: Long,
    ): BoardDownloadResult {
        var after = store.historyCursor()
        while (after < revision) {
            when (val page = snapshots.readPage(profile, credentials, "history", revision, after.toString())) {
                is SnapshotReadResult.Failed -> return page.failure
                SnapshotReadResult.RevisionChanged -> return BoardDownloadResult.Failure.RetryLater
                is SnapshotReadResult.Page -> {
                    after = store.appendHistory(profile, revision, after, page)
                }
            }
        }
        return BoardDownloadResult.UpToDate(revision)
    }

    private suspend fun snapshot(
        profile: DownloadProfile, credentials: SyncCredentials, expected: Long?,
    ): BoardDownloadResult {
        repeat(2) {
            val result = snapshotAttempt(profile, credentials, expected)
            if (result != null) return result
        }
        return BoardDownloadResult.Failure.RetryLater
    }

    /** Null means the server moved while pages were being staged. */
    private suspend fun snapshotAttempt(
        profile: DownloadProfile, credentials: SyncCredentials, expected: Long?,
    ): BoardDownloadResult? {
        val attempt = Uuid.random().toString()
        store.beginSnapshot(profile, expected, attempt)
        var revision: Long? = null
        for (entity in DownloadEntity.entries) {
            var after: String? = null
            while (true) {
                currentCoroutineContext().ensureActive()
                when (val page = snapshots.read(profile, credentials, entity, revision, after)) {
                    is SnapshotReadResult.Failed -> return page.failure
                    SnapshotReadResult.RevisionChanged -> return null
                    is SnapshotReadResult.Page -> {
                        revision = page.revision
                        store.stageSnapshot(profile, expected, attempt, entity, page.rows)
                        if (page.lastPage) break
                        after = page.rows.last().id
                    }
                }
            }
        }
        val finished = checkNotNull(revision)
        store.installSnapshot(profile, expected, attempt, finished)
        return BoardDownloadResult.UpToDate(finished)
    }
}
