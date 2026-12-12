package app.assister.data.board

import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Wire-level event; it is not applied to the user's database here. */
internal data class RevisionEvent(
    val revision: Long,
    val workspaceId: String,
    val operationId: String,
    val eventIndex: Int,
    val eventCount: Int,
    val entityType: String,
    val entityId: String,
    val action: String,
    val data: JsonObject?,
)

internal data class RevisionPageResult(
    val completeGroups: List<List<RevisionEvent>>,
    /** Only complete groups are safe for a caller to commit, together with their data. */
    val completeCursor: Long,
    /** Next remote page can be requested here while this assembler stays alive. */
    val readCursor: Long,
)

internal class RevisionGroupTooLarge : Exception()

/** Buffers incomplete operations across pages. No network, persistence or automatic sync. */
internal class RevisionGroupAssembler(initialCursor: Long, private val maxGroupBytes: Long = 16L * 1024 * 1024) {
    init { require(initialCursor >= 0 && maxGroupBytes > 0) }
    internal val readMutex = Mutex()
    private var boundAccount: String? = null
    internal fun bindAccount(accountId: String): Boolean {
        if (accountId.isBlank()) return false
        val existing = boundAccount
        if (existing != null) return existing == accountId
        boundAccount = accountId
        return true
    }
    private var readCursor = initialCursor
    val nextReadCursor: Long get() = readCursor
    private var completeCursor = initialCursor
    private var pending = emptyList<RevisionEvent>()
    private var pendingBytes = 0L
    private var uncommitted: RevisionPageResult? = null
    internal val awaitingCommit: Boolean get() = uncommitted != null

    /** Retain the batch for retry until data and cursor have committed atomically. */
    suspend fun pendingCommit(): RevisionPageResult? = readMutex.withLock { uncommitted }

    /** Call only after the caller commits this exact batch and cursor to its database. */
    suspend fun acknowledgeCommitted(cursor: Long): Boolean = readMutex.withLock {
        if (uncommitted?.completeCursor != cursor) return@withLock false
        uncommitted = null
        true
    }

    /** Invalid pages do not alter any previously buffered state. */
    fun accept(page: List<RevisionEvent>): RevisionPageResult {
        require(uncommitted == null) { "Previous revision groups have not been committed" }
        require(page.size <= 200)
        var nextRead = readCursor
        var nextComplete = completeCursor
        var group = pending.toMutableList()
        var groupBytes = pendingBytes
        val completed = mutableListOf<List<RevisionEvent>>()
        for (event in page) {
            require(nextRead < Long.MAX_VALUE && event.revision == nextRead + 1)
            require(event.eventCount in 1..10001 && event.eventIndex in 0 until event.eventCount)
            require(event.workspaceId.isNotBlank() && event.operationId.isNotBlank() && event.entityType.isNotBlank() && event.entityId.isNotBlank())
            require((event.action == "upsert" && event.data != null) || (event.action == "delete" && event.data == null))
            if (group.isEmpty()) require(event.eventIndex == 0)
            else {
                val first = group.first()
                require(event.workspaceId == first.workspaceId && event.operationId == first.operationId && event.eventCount == first.eventCount)
                require(event.eventIndex == group.size)
            }
            val eventBytes = listOf(event.workspaceId, event.operationId, event.entityType, event.entityId, event.action)
                .sumOf { it.encodeToByteArray().size.toLong() } + (event.data?.toString()?.encodeToByteArray()?.size?.toLong() ?: 0L)
            if (eventBytes > maxGroupBytes - groupBytes) throw RevisionGroupTooLarge()
            groupBytes += eventBytes
            group.add(event)
            nextRead = event.revision
            if (group.size == event.eventCount) {
                completed.add(group.toList())
                nextComplete = nextRead
                group = mutableListOf()
                groupBytes = 0
            }
        }
        readCursor = nextRead
        completeCursor = nextComplete
        pending = group.toList()
        pendingBytes = groupBytes
        val result = RevisionPageResult(completed, completeCursor, readCursor)
        if (completed.isNotEmpty()) uncommitted = result
        return result
    }
}
