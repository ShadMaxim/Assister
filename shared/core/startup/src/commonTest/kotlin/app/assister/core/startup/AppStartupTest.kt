package app.assister.core.startup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest

class AppStartupTest {
    private class Step(
        override val name: String,
        override val order: Int,
        override val runsInBackground: Boolean = false,
        override val ongoing: Boolean = false,
        private val log: MutableList<String>,
        private val block: suspend () -> String = { "ok" },
    ) : StartupStep {
        override suspend fun run(): String {
            log += name
            return block()
        }
    }

    @Test fun stepsRunInDeclaredOrder() = runTest {
        val log = mutableListOf<String>()
        val steps = setOf(
            Step("индекс", StartupOrder.SEARCH_INDEX, log = log),
            Step("недели", StartupOrder.CATCH_UP_WEEKS, log = log),
            Step("прототип", StartupOrder.PROTOTYPE_IMPORT, log = log),
            Step("пояс", StartupOrder.ACCOUNT_TIME_ZONE, log = log),
        )
        AppStartup(steps).run(backgroundScope) {}
        assertEquals(listOf("прототип", "пояс", "недели", "индекс"), log)
    }

    @Test fun failedStepDoesNotStopTheRest() = runTest {
        val log = mutableListOf<String>()
        val results = mutableListOf<StartupResult>()
        val steps = setOf(
            Step("пояс", StartupOrder.ACCOUNT_TIME_ZONE, log = log) { error("база заблокирована") },
            Step("недели", StartupOrder.CATCH_UP_WEEKS, log = log) { "закрыто 2" },
        )
        AppStartup(steps).run(backgroundScope, results::add)
        assertEquals(listOf("пояс", "недели"), log)
        assertEquals("база заблокирована", assertIs<StartupResult.Failed>(results[0]).error.message)
        assertEquals(StartupResult.Completed("недели", "закрыто 2"), results[1])
    }

    @Test fun backgroundStepsDoNotDelayStartup() = runTest {
        val log = mutableListOf<String>()
        val release = CompletableDeferred<Unit>()
        val results = mutableListOf<StartupResult>()
        val steps = setOf(
            Step("индекс", StartupOrder.SEARCH_INDEX, runsInBackground = true, log = log) { release.await(); "перестроен" },
            Step("недели", StartupOrder.CATCH_UP_WEEKS, log = log),
        )
        AppStartup(steps).run(backgroundScope, results::add)
        assertEquals(listOf("недели"), results.map { it.step })
        release.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf("недели", "индекс"), results.map { it.step })
        assertTrue(log.containsAll(listOf("недели", "индекс")))
    }

    @Test fun ongoingMonitorsStartAfterBackgroundSetupWithoutBlockingEachOther() = runTest {
        val log = mutableListOf<String>()
        val waitForever = CompletableDeferred<Unit>()
        val steps = setOf(
            Step("монитор 1", 500, runsInBackground = true, ongoing = true, log = log) { waitForever.await(); "готово" },
            Step("монитор 2", 600, runsInBackground = true, ongoing = true, log = log) { waitForever.await(); "готово" },
            Step("индекс", 400, runsInBackground = true, log = log),
        )
        AppStartup(steps).run(backgroundScope) {}
        testScheduler.runCurrent()
        assertEquals(listOf("индекс", "монитор 1", "монитор 2"), log)
    }

    @Test fun orderPutsPrototypeBeforeTimeZoneBeforeWeeksBeforeIndex() {
        val order = listOf(StartupOrder.PROTOTYPE_IMPORT, StartupOrder.ACCOUNT_TIME_ZONE, StartupOrder.CATCH_UP_WEEKS, StartupOrder.SEARCH_INDEX)
        assertEquals(order.sorted(), order)
        assertEquals(order.size, order.toSet().size)
    }
}
