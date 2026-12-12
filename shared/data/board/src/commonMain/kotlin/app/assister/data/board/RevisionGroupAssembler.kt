package app.assister.data.board

import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.sync.Mutex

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

/** Buffers incomplete operations across pages. No network, persistence or automatic sync. */
internal class RevisionGroupAssembler(initialCursor: Long) {
    init { require(initialCursor >= 0) }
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

    /** Invalid pages do not alter any previously buffered state. */
    fun accept(page: List<RevisionEvent>): RevisionPageResult {
        require(page.size <= 200)
        var nextRead = readCursor
        var nextComplete = completeCursor
        var group = pending.toMutableList()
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
            group.add(event)
            nextRead = event.revision
            if (group.size == event.eventCount) {
                completed.add(group.toList())
                nextComplete = nextRead
                group = mutableListOf()
            }
        }
        readCursor = nextRead
        completeCursor = nextComplete
        pending = group.toList()
        return RevisionPageResult(completed, completeCursor, readCursor)
    }
}
