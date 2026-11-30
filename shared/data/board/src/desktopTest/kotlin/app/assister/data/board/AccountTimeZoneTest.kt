package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.EntityType
import app.assister.core.time.AccountTimeZoneSettings
import app.assister.core.time.StoredAccountTimeZoneProvider
import app.assister.domain.impl.usecase.DefaultCatchUpWeeksUseCase
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import app.assister.domain.impl.usecase.DefaultGetCurrentWeekUseCase
import app.assister.domain.impl.usecase.DefaultLoadAccountTimeZoneUseCase
import app.assister.domain.impl.usecase.DefaultScheduleAccountTimeZoneChangeUseCase
import java.nio.file.Files
import java.util.TimeZone as JavaTimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class AccountTimeZoneTest {
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }
    private val minsk = TimeZone.of("Europe/Minsk")
    private val la = TimeZone.of("America/Los_Angeles")
    private val tokyo = TimeZone.of("Asia/Tokyo")

    private fun open(path: String) = Room.databaseBuilder<AssisterDatabase>(name = path).setDriver(BundledSQLiteDriver()).build()
    private fun repo(db: AssisterDatabase, clock: Clock) =
        RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())

    /** Меняет системный пояс JVM на время блока, как при поездке. */
    private inline fun <T> withSystemZone(id: String, block: () -> T): T {
        val previous = JavaTimeZone.getDefault()
        JavaTimeZone.setDefault(JavaTimeZone.getTimeZone(id))
        try { return block() } finally { JavaTimeZone.setDefault(previous) }
    }

    @Test fun deviceZoneIsSavedOnceAndTravelDoesNotMoveBoundary() = runTest {
        val dir = Files.createTempDirectory("assister-account-zone")
        try {
            val clock = MutableClock(Instant.parse("2026-12-02T10:00:00Z"))
            var db = open(dir.resolve("db").toString())
            var provider = StoredAccountTimeZoneProvider(clock)
            withSystemZone("Europe/Minsk") { DefaultLoadAccountTimeZoneUseCase(repo(db, clock), provider)() }
            assertEquals(AccountTimeZoneSettings(minsk), repo(db, clock).accountTimeZone())
            val boundary = DefaultGetCurrentWeekUseCase(clock, provider)().closesAt

            db.close(); db = open(dir.resolve("db").toString()); provider = StoredAccountTimeZoneProvider(clock)
            withSystemZone("America/Los_Angeles") {
                assertEquals(AccountTimeZoneSettings(minsk), DefaultLoadAccountTimeZoneUseCase(repo(db, clock), provider)())
                assertEquals(minsk, provider.current())
                assertEquals(boundary, DefaultGetCurrentWeekUseCase(clock, provider)().closesAt)
            }
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun changeIsDeferredReplacedCancelledAndJournaled() = runTest {
        val dir = Files.createTempDirectory("assister-account-zone-change")
        try {
            val clock = MutableClock(Instant.parse("2026-12-02T10:00:00Z"))
            var db = open(dir.resolve("db").toString())
            val provider = StoredAccountTimeZoneProvider(clock)
            val repo = repo(db, clock)
            repo.initAccountTimeZone(AccountTimeZoneSettings(minsk)).also(provider::update)
            val schedule = DefaultScheduleAccountTimeZoneChangeUseCase(repo, provider, clock)
            val boundary = Instant.parse("2026-12-06T21:00:00Z")

            assertEquals(AccountTimeZoneSettings(minsk, la, boundary), schedule(la))
            assertEquals(minsk, provider.current())
            assertEquals(AccountTimeZoneSettings(minsk, tokyo, boundary), schedule(tokyo))
            assertEquals(AccountTimeZoneSettings(minsk), schedule(minsk))
            assertEquals(AccountTimeZoneSettings(minsk), repo.observeAccountTimeZone().first())
            schedule(la)
            // Начальная запись и четыре смены — по три операции журнала.
            assertEquals(15, db.boardDao().operationsFor("local").count { it.entityType == EntityType.ACCOUNT })

            db.close(); db = open(dir.resolve("db").toString())
            assertEquals(AccountTimeZoneSettings(minsk, la, boundary), repo(db, clock).accountTimeZone())
            clock.instant = boundary
            provider.update(requireNotNull(repo(db, clock).accountTimeZone()))
            assertEquals(la, provider.current())
            // После вступления в силу новая смена отсчитывается от действующего пояса.
            val next = DefaultScheduleAccountTimeZoneChangeUseCase(repo(db, clock), provider, clock)(tokyo)
            assertEquals(la, next.current); assertEquals(Instant.parse("2026-12-14T08:00:00Z"), next.pendingFrom)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun catchUpThroughZoneChangeClosesEachWeekOnce() = runTest {
        val dir = Files.createTempDirectory("assister-account-zone-catchup")
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            val db = open(dir.resolve("db").toString())
            val repo = repo(db, clock)
            val provider = StoredAccountTimeZoneProvider(clock)
            repo.initAccountTimeZone(AccountTimeZoneSettings(minsk)).also(provider::update)
            val catchUp = DefaultCatchUpWeeksUseCase(repo, DefaultCloseWeekUseCase(repo, clock, provider), clock, provider)
            assertEquals(0, catchUp().size)
            DefaultScheduleAccountTimeZoneChangeUseCase(repo, provider, clock)(la)

            // Старая граница пройдена, но в Лос-Анджелесе ещё воскресенье: закрыта только неделя 23.11.
            clock.instant = Instant.parse("2026-11-29T22:00:00Z")
            assertEquals(1, catchUp().size)
            assertEquals(LocalDate(2026, 11, 23), repo.lastClosedWeek())
            assertEquals(LocalDate(2026, 11, 30), DefaultGetCurrentWeekUseCase(clock, provider)().start)
            // Переходная неделя закрывается в понедельник 00:00 по Лос-Анджелесу, затем ещё две пропущенные.
            clock.instant = Instant.parse("2026-12-07T07:59:59Z")
            assertEquals(0, catchUp().size)
            clock.instant = Instant.parse("2026-12-21T08:00:00Z")
            assertEquals(3, catchUp().size)
            assertEquals(LocalDate(2026, 12, 14), repo.lastClosedWeek())
            assertEquals(0, catchUp().size)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
