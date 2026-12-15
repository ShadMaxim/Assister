package app.assister.data.board

import app.assister.core.auth.AccountSyncAccess
import app.assister.domain.api.model.SyncOutcome
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal fun interface RevisionSignals {
    fun listen(account: String, access: AccountSyncAccess): Flow<Unit>
}

/** Signals carry no data. Only the normal coordinator may advance a durable cursor. */
internal suspend fun monitorRevisions(
    pending: Flow<Long>,
    signals: Flow<Unit>,
    changed: suspend () -> Boolean,
    exchange: suspend () -> SyncOutcome?,
) {
    val tail = pending.distinctUntilChanged()
    val safetyCheck = flow {
        while (true) {
            delay(30_000)
            emit(Unit)
        }
    }
    var retry = false
    merge(tail.filter { it > 0 }.map { Unit }, signals, safetyCheck)
        .onStart { emit(Unit) }
        .conflate()
        .collect {
            delay(650)
            try {
                if (retry || tail.first() > 0 || changed()) {
                    val result = exchange()
                    retry = when (result) {
                        null, SyncOutcome.Limit, SyncOutcome.Offline, SyncOutcome.RetryLater -> true
                        else -> false
                    }
                    if (retry) delay(2_000)
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                retry = true
            } catch (_: Exception) {
                retry = true
                delay(5_000)
            }
        }
}
