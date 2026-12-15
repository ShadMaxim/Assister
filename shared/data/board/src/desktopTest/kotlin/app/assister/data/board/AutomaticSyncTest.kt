package app.assister.data.board

import app.assister.domain.api.model.SyncOutcome
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class AutomaticSyncTest {
    @Test fun onlyOwnBroadcastAndJoinWakeTheClient() {
        val topic = "realtime:sync:a"
        val revision = """{"topic":"$topic","event":"broadcast","payload":{"event":"revision"}}"""
        assertNull(parseSignal(revision, "realtime:sync:b"))
        assertNull(parseSignal("broken", topic))
        assertEquals("revision", parseSignal(revision, topic))
        assertEquals("1", parseSignal("""{"topic":"$topic","event":"phx_reply","payload":{"status":"ok"}}""", topic))
        assertEquals("close", parseSignal("""{"topic":"$topic","event":"phx_error"}""", topic))
        assertEquals("2", parseSignal("""{"topic":"phoenix","event":"phx_reply","ref":"2","payload":{"status":"ok"}}""", topic))
    }

    @Test fun duplicateSignalsOfflineRecoveryBurstAndCancellation() = runTest {
        val queue = MutableStateFlow(0L)
        val signals = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        var dirty = false
        var attempts = 0
        val job = backgroundScope.launch {
            monitorRevisions(queue, signals, { dirty }) {
                attempts++
                if (attempts == 1) SyncOutcome.Offline else {
                    queue.value = 0
                    dirty = false
                    SyncOutcome.Success
                }
            }
        }
        advanceTimeBy(1_000)
        assertEquals(0, attempts)
        queue.value = 1
        advanceTimeBy(100)
        queue.value = 2
        advanceTimeBy(1_000)
        assertEquals(1, attempts)
        advanceTimeBy(4_000)
        assertEquals(2, attempts)
        dirty = true
        repeat(5) { signals.tryEmit(Unit) }
        advanceTimeBy(3_000)
        assertEquals(3, attempts)
        dirty = true
        advanceTimeBy(31_000)
        assertEquals(4, attempts)
        job.cancelAndJoin()
        queue.value = 3
        advanceTimeBy(60_000)
        assertEquals(4, attempts)
    }
}
