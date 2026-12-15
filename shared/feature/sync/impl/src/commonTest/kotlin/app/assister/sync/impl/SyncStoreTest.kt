package app.assister.sync.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.*
import app.assister.sync.api.*
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class SyncStoreTest {
    @Test fun dismissKeepsSingleExchangeAndRetryUsesSelectedId() = runTest {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val dispatchers = object : AppDispatchers {
            override val main = dispatcher
            override val mainImmediate = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        }
        val queue = MutableStateFlow(listOf(UnsentChange("one", "Задача", "Правка", 0L, null)))
        val gate = CompletableDeferred<Unit>()
        var decision: ConflictAction? = null
        var attempts = 0
        var repeated: String? = null
        var automatic = false
        val store = SyncStoreFactory(DefaultStoreFactory(), dispatchers, AccountTimeZoneProvider { TimeZone.UTC },
            { flowOf(SyncStatus(false, "test@example.org", true)) }, { queue }, { flowOf(emptyList()) },
            { attempts++; gate.await(); SyncOutcome.Success }, { repeated = it }, { _, action -> decision = action; ConflictResult.Finished },
            { automatic = it },
            { action ->
                when (action) {
                    ImportAction.Preview -> ImportResult.Preview(listOf("Дом"), 2, 1)
                    ImportAction.Confirm -> ImportResult.Queued
                    else -> ImportResult.Cancelled
                }
            }).create()
        try {
            runCurrent()
            store.accept(SyncIntent.SetAutomatic(true))
            assertTrue(automatic)
            store.accept(SyncIntent.PreviewImport)
            assertEquals(2, store.state.preview?.cards)
            store.accept(SyncIntent.CancelImport)
            assertNull(store.state.preview)
            store.accept(SyncIntent.PreviewImport)
            store.accept(SyncIntent.ConfirmImport)
            assertNull(store.state.preview)
            assertEquals(0, attempts)
            assertEquals("В очереди 1", store.state.label)
            store.accept(SyncIntent.Open)
            store.accept(SyncIntent.Send())
            store.accept(SyncIntent.Close)
            store.accept(SyncIntent.Send())
            assertFalse(store.state.open)
            assertTrue(store.state.busy)
            assertEquals(1, attempts)
            gate.complete(Unit)
            runCurrent()
            assertFalse(store.state.busy)
            queue.value = listOf(queue.value.single().copy(rejection = "conflict"))
            runCurrent()
            store.accept(SyncIntent.Send("foreign"))
            assertNull(repeated)
            store.accept(SyncIntent.Send("one"))
            assertEquals("one", repeated)
            val deleted = UnsentChange("a", "Удалена", "Правка", 1, "card_deleted",
                DeletedCardConflict("текст", 0, false, false))
            queue.value = listOf(deleted, deleted.copy(id = "b"), deleted.copy(id = "move",
                conflict = deleted.conflict!!.copy(proposed = null)))
            runCurrent()
            assertEquals("a", store.state.selected?.id)
            assertFalse(store.state.changes.any { it.retry })
            store.accept(SyncIntent.DismissConflict)
            assertEquals("b", store.state.selected?.id)
            store.accept(SyncIntent.CreateCard("a"))
            assertEquals("b", store.state.selected?.id)
            store.accept(SyncIntent.CreateCard("b"))
            assertNull(store.state.selected)
            store.accept(SyncIntent.ShowConflict("a"))
            assertEquals("текст", store.state.selected?.conflict?.text)
            store.accept(SyncIntent.DismissConflict)
            queue.value = listOf(UnsentChange("w", "Отчёт", "Перенос", 1, "week_closed",
                week = ClosedWeekConflict("2026-12-07", "2026-12-14", "План", false)))
            runCurrent()
            assertEquals("w", store.state.selected?.id)
            assertFalse(store.state.changes.single().retry)
            store.accept(SyncIntent.DismissConflict)
            assertNull(store.state.selected)
            store.accept(SyncIntent.ShowConflict("w"))
            assertTrue(requireNotNull(store.state.selected?.week).destination.contains("План"))
            store.accept(SyncIntent.DecideWeek("w", true))
            assertEquals(ConflictAction.Move("2026-12-14"), decision)
            assertNull(store.state.selected)
        } finally {
            store.dispose()
            isAssertOnMainThreadEnabled = previous
        }
    }

    @Test fun modesAndAccountTime() {
        val profile = SyncStatus(false, "a@example.org", true, 10)
        fun state(outcome: SyncOutcome, p: SyncStatus = profile) = syncUiState(p, emptyList(),
            listOf(SyncSession(1, 0, 0, 0, 0, 0, outcome, 10)), TimeZone.of("Europe/Minsk"))
        assertEquals("1970-01-01 03:00", state(SyncOutcome.Success).lastSuccess)
        assertEquals(SyncTone.Ok, state(SyncOutcome.Success).tone)
        assertEquals("Повторить отправку", state(SyncOutcome.Offline).sendLabel)
        assertTrue(state(SyncOutcome.Limit).detail.contains("500"))
        assertNull(state(SyncOutcome.Success, profile.copy(email = null)).sendLabel)
        assertNull(state(SyncOutcome.Success, SyncStatus(true)).sendLabel)
    }
}
