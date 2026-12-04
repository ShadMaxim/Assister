package app.assister.desktop

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.impl.week.WeekBoundaryMonitor
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.data.board.RoomBoardRepository
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.usecase.CatchUpWeeksUseCase
import app.assister.domain.impl.usecase.DefaultCatchUpWeeksUseCase
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import app.assister.domain.impl.usecase.DefaultGetCurrentWeekUseCase
import app.assister.domain.impl.week.WeekCalendar
import java.nio.file.Files
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Сценарий отладочного окна W06 без окна: те же переходы часов, что у кнопок
 * «Воскресенье 23:59:50», «Следующая граница» и «Пропустить 3 недели (3 закрытия)», на временной базе.
 */
class WeekDebugFlowTest {
    private class MutableClock(@Volatile var instant: Instant) : Clock { override fun now() = instant }

    @Test fun sundayBoundaryAndSkippedWeeksCloseInOrder() = runBlocking {
        val dir = Files.createTempDirectory("assister-week-debug-test")
        val db = Room.databaseBuilder<AssisterDatabase>(name = dir.resolve("db").toString()).setDriver(BundledSQLiteDriver()).build()
        try {
            val zone = TimeZone.UTC
            val clock = MutableClock(Instant.parse("2026-11-26T12:00:00Z"))
            val repo = RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val current = repo.observeBoard(project).first()!!.columns[0].id
            repo.addCard(current, "Открытая")
            /** На каждую проверку: сколько недель закрыто и последняя закрытая неделя. */
            val closed = Collections.synchronizedList(mutableListOf<Pair<Int, LocalDate?>>())
            val checks = Collections.synchronizedList(mutableListOf<Instant>())
            val real = DefaultCatchUpWeeksUseCase(repo, DefaultCloseWeekUseCase(repo, clock) { zone }, clock) { zone }
            val catchUp = object : CatchUpWeeksUseCase {
                override suspend fun invoke(): List<CloseWeekResult.Closed> =
                    real().also { results -> closed += results.size to repo.lastClosedWeek(); checks += clock.now() }
            }
            val dispatchers = object : AppDispatchers {
                override val main = Dispatchers.Default
                override val mainImmediate = Dispatchers.Default
                override val io = Dispatchers.IO
                override val default = Dispatchers.Default
            }
            val monitor = WeekBoundaryMonitor(clock, DefaultGetCurrentWeekUseCase(clock) { zone }, catchUp, dispatchers)
            val job = launch(Dispatchers.Default) { monitor.run() }
            suspend fun refreshAt(instant: Instant) {
                val before = checks.size
                clock.instant = instant
                monitor.requestRefresh()
                withTimeout(10.seconds) { while (checks.size == before) delay(10) }
            }
            withTimeout(10.seconds) { while (checks.isEmpty()) delay(10) }
            fun boundary() = WeekCalendar.periodAt(clock.now(), zone).closesAt

            refreshAt(boundary() - 10.seconds)
            assertEquals(0 to null, closed.last())
            refreshAt(boundary())
            assertEquals(1 to LocalDate(2026, 11, 23), closed.last())
            refreshAt(boundary() + 14.days)
            assertEquals(3 to LocalDate(2026, 12, 14), closed.last())
            assertEquals(LocalDate(2026, 12, 14), repo.lastClosedWeek())
            // Все закрытия догона пишутся с одним временем, поэтому берём наибольшее значение счётчика.
            assertEquals(4, repo.observeBoard(project).first()!!.columns[0].cards.single().let { db.boardDao().operationsFor(it.id.value) }
                .filter { it.field == "carry_count" }.maxOf { it.value!!.toInt() })
            job.cancelAndJoin()
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }
}
