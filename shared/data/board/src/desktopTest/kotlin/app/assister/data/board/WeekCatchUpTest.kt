package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.domain.api.model.ProjectId
import app.assister.domain.impl.usecase.DefaultCatchUpWeeksUseCase
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone

class WeekCatchUpTest {
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    private fun repo(db: AssisterDatabase, clock: Clock) =
        RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())

    private fun catchUp(db: AssisterDatabase, clock: Clock, zone: TimeZone = TimeZone.UTC): DefaultCatchUpWeeksUseCase {
        val repo = repo(db, clock)
        return DefaultCatchUpWeeksUseCase(repo, DefaultCloseWeekUseCase(repo, clock) { zone }, clock) { zone }
    }

    private suspend fun AssisterDatabase.closed() = listOf("2026-11-23", "2026-11-30", "2026-12-07", "2026-12-14")
        .mapNotNull { boardDao().closedWeek(it) }

    private suspend fun RoomBoardRepository.seed(): ProjectId {
        val project = createProject("Проект")
        val (current, next) = assertNotNull(observeBoard(project).first()).columns.map { it.id }
        addCard(current, "A"); addCard(next, "N")
        return project
    }

    @Test fun firstLaunchOnlyRemembersCurrentWeek() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-26T12:00:00Z"))
        val db = inMemoryDatabase()
        repo(db, clock).seed()
        assertEquals(emptyList(), catchUp(db, clock)())
        assertEquals(emptyList(), catchUp(db, clock)())
        assertEquals("2026-11-23", db.boardDao().meta(RoomBoardRepository.WEEK_TRACKING_START))
        assertEquals(emptyList(), db.closed())
        db.close()
    }

    @Test fun idleWeeksCloseInOrderCountEveryCarryAndRestartChangesNothing() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-26T12:00:00Z"))
        val db = inMemoryDatabase()
        val repo = repo(db, clock)
        val project = repo.seed()
        catchUp(db, clock)()
        clock.instant = Instant.parse("2026-12-16T09:00:00Z") // простой: прошли три границы
        val closed = catchUp(db, clock)()
        assertEquals(listOf(1, 2, 2), closed.map { it.summary.carried })
        assertEquals(listOf(1, 0, 0), closed.map { it.summary.raised })
        assertEquals(listOf("2026-11-23", "2026-11-30", "2026-12-07"), db.closed().map { it.weekStart })
        assertEquals(listOf(0, 0, 0), db.closed().map { it.archivedCount }) // пустые архивы: строки есть, архив их не покажет
        val board = assertNotNull(repo.observeBoard(project).first())
        assertEquals(listOf("A", "N"), board.columns[0].cards.map { it.title })
        val a = board.columns[0].cards[0].id.value
        assertEquals(listOf("1", "2", "3"), db.boardDao().operationsFor(a).filter { it.field == "carry_count" }.mapNotNull { it.value }.sorted())
        val operations = db.boardDao().operationsFor(a).size
        assertEquals(emptyList(), catchUp(db, clock)())
        assertEquals(board, repo.observeBoard(project).first())
        assertEquals(operations, db.boardDao().operationsFor(a).size)
        db.close()
    }

    @Test fun failureMidwayKeepsClosedWeeksAndNextLaunchResumes() = runTest {
        val dir = Files.createTempDirectory("assister-catch-up")
        val path = dir.resolve("db").toString()
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = path).setDriver(BundledSQLiteDriver()).build()
            val clock = MutableClock(Instant.parse("2026-11-26T12:00:00Z"))
            var db = open()
            repo(db, clock).seed(); catchUp(db, clock)(); db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.createStatement().use { it.execute("CREATE TRIGGER fail_week BEFORE INSERT ON operations WHEN NEW.entity_type = 'week' AND NEW.entity_id = '2026-11-30' BEGIN SELECT RAISE(ABORT, 'journal failure'); END") } }
            clock.instant = Instant.parse("2026-12-16T09:00:00Z")
            db = open()
            assertFailsWith<Exception> { catchUp(db, clock)() }
            assertEquals(listOf("2026-11-23"), db.closed().map { it.weekStart })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.createStatement().use { it.execute("DROP TRIGGER fail_week") } }
            db = open()
            assertEquals(2, catchUp(db, clock)().size)
            assertEquals(listOf("2026-11-23", "2026-11-30", "2026-12-07"), db.closed().map { it.weekStart })
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun boundaryFollowsAccountZoneAcrossDaylightSaving() = runTest {
        val zone = TimeZone.of("Europe/Berlin")
        val clock = MutableClock(Instant.parse("2026-03-18T12:00:00Z"))
        val db = inMemoryDatabase()
        catchUp(db, clock, zone)()
        clock.instant = Instant.parse("2026-03-29T21:59:59Z")
        assertEquals(1, catchUp(db, clock, zone)().size)
        assertNull(db.boardDao().closedWeek("2026-03-23"))
        clock.instant = Instant.parse("2026-03-29T22:00:00Z")
        assertEquals(1, catchUp(db, clock, zone)().size)
        assertNotNull(db.boardDao().closedWeek("2026-03-23"))
        db.close()
    }
}
