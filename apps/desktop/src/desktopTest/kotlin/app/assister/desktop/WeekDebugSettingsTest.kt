package app.assister.desktop

import app.assister.core.time.SystemAccountTimeZoneProvider
import app.assister.core.time.TimeBindings
import app.assister.domain.impl.usecase.DefaultGetCurrentWeekUseCase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class WeekDebugSettingsTest {
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    @Test fun timeAndZoneSurviveRestartAndKeepTicking() {
        val dir = Files.createTempDirectory("assister-debug-settings")
        try {
            val file = dir.resolve(WeekDebugSettings.FILE_NAME)
            val real = MutableClock(Instant.parse("2026-11-30T10:00:00Z"))
            val first = WeekDebugSettings(file, real)
            assertEquals(real.instant, first.now())
            first.setTime(Instant.parse("2026-12-06T23:59:50Z"))
            first.setZone("Asia/Tokyo")

            real.instant += 2.hours
            val restarted = WeekDebugSettings(file, real)
            assertEquals(Instant.parse("2026-12-07T01:59:50Z"), restarted.now())
            assertEquals(TimeZone.of("Asia/Tokyo"), restarted.zone())

            restarted.resetTime(); restarted.setZone(null)
            val reset = WeekDebugSettings(file, real)
            assertEquals(real.instant, reset.now())
            assertNull(reset.zone())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun debugZoneMovesWeekBoundaryOnlyWhenSet() {
        val instant = Instant.parse("2026-11-29T16:00:00Z") // воскресенье в UTC, понедельник 01:00 в Токио
        val clock = object : Clock { override fun now() = instant }
        val provider = SystemAccountTimeZoneProvider()
        val previous = TimeBindings.debugTimeZone
        try {
            TimeBindings.debugTimeZone = { TimeZone.UTC }
            assertEquals(LocalDate(2026, 11, 23), DefaultGetCurrentWeekUseCase(clock, provider)().start)
            TimeBindings.debugTimeZone = { TimeZone.of("Asia/Tokyo") }
            assertEquals(LocalDate(2026, 11, 30), DefaultGetCurrentWeekUseCase(clock, provider)().start)
            TimeBindings.debugTimeZone = { null }
            assertEquals(TimeZone.currentSystemDefault(), provider.current())
        } finally {
            TimeBindings.debugTimeZone = previous
        }
    }
}
