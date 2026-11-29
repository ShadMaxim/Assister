package app.assister.desktop

import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.usecase.CatchUpWeeksUseCase
import app.assister.domain.impl.usecase.DefaultGetCurrentWeekUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopWeekMonitorTest {
    @Test
    fun checksAtTheBoundaryWithoutWindowActivation() = runTest {
        val origin = Instant.parse("2026-11-29T23:59:59Z")
        val clock = object : Clock { override fun now() = origin + testScheduler.currentTime.milliseconds }
        val currentWeek = DefaultGetCurrentWeekUseCase(clock) { TimeZone.UTC }
        val checked = mutableListOf<LocalDate>()
        val catchUp = object : CatchUpWeeksUseCase {
            override suspend fun invoke(): List<CloseWeekResult.Closed> {
                checked += currentWeek().start
                return emptyList()
            }
        }
        val monitor = DesktopWeekMonitor(clock, currentWeek, catchUp, StandardTestDispatcher(testScheduler))
        backgroundScope.launch { monitor.run() }

        advanceTimeBy(999)
        assertEquals(listOf(LocalDate(2026, 11, 23)), checked)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(LocalDate(2026, 11, 23), LocalDate(2026, 11, 30)), checked)
    }

    @Test
    fun wakeChecksWallClockImmediatelyAndCoalescesRepeatedRequests() = runTest {
        var instant = Instant.parse("2026-11-26T12:00:00Z")
        val clock = object : Clock { override fun now() = instant }
        val currentWeek = DefaultGetCurrentWeekUseCase(clock) { TimeZone.UTC }
        val checked = mutableListOf<LocalDate>()
        val catchUp = object : CatchUpWeeksUseCase {
            override suspend fun invoke(): List<CloseWeekResult.Closed> {
                checked += currentWeek().start
                return emptyList()
            }
        }
        val monitor = DesktopWeekMonitor(clock, currentWeek, catchUp, StandardTestDispatcher(testScheduler))
        backgroundScope.launch { monitor.run() }
        runCurrent()

        instant += 21.days
        repeat(3) { monitor.requestRefresh() }
        runCurrent()

        assertEquals(listOf(LocalDate(2026, 11, 23), LocalDate(2026, 12, 14)), checked)
        assertEquals(0L, testScheduler.currentTime)
    }
}
