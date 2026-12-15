package app.assister.domain.api.model

data class SyncStatus(
    val local: Boolean,
    val email: String? = null,
    val workspaceReady: Boolean = false,
    val revision: Long? = null,
    val importOperation: String? = null,
    val automatic: Boolean = false,
)

data class UnsentChange(
    val id: String,
    val title: String,
    val action: String,
    val created: Long,
    val rejection: String?,
    val conflict: DeletedCardConflict? = null,
    val week: ClosedWeekConflict? = null,
)

data class ClosedWeekConflict(val target: String, val suggested: String, val column: String, val seen: Boolean)

sealed interface ConflictAction {
    data object Close : ConflictAction
    data object Create : ConflictAction
    data object CreateInInbox : ConflictAction
    data object CancelMove : ConflictAction
    data class Move(val week: String) : ConflictAction
}
enum class ConflictResult { Finished, ConfirmInbox, WeekChanged }

data class DeletedCardConflict(
    val proposed: String?,
    val deletedAt: Long,
    val seen: Boolean,
    val created: Boolean,
)

enum class SyncOutcome {
    Success, Offline, RetryLater, NeedsAuthentication, ProfileUnavailable, InvalidResponse,
    PayloadTooLarge, CursorAhead, RevisionGap, LocalStorage, Limit, Deferred, Rejected, RetryUnavailable,
}

data class SyncSession(
    val id: Long,
    val finished: Long,
    val lastSuccess: Long?,
    val accepted: Int,
    val pending: Int,
    val rejected: Int,
    val outcome: SyncOutcome,
    val revision: Long?,
)
