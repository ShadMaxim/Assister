package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.Migration10To11
import app.assister.core.database.Migration11To12
import app.assister.core.database.Migration12To13
import app.assister.domain.api.model.ProjectId
import app.assister.domain.impl.usecase.DefaultCatchUpWeeksUseCase
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import app.assister.domain.impl.usecase.DefaultGetCurrentWeekUseCase
import app.assister.domain.impl.usecase.DefaultObserveCurrentWeekUseCase
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.LocalDate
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

    @Test fun importedArchiveDoesNotMoveTrackingBackwards() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-26T12:00:00Z"))
        val db = inMemoryDatabase()
        try {
            val board = repo(db, clock)
            board.seed()
            catchUp(db, clock)()
            db.boardDao().confirmWeek(
                app.assister.core.database.entity.ClosedWeekEntity("2024-01-01", 100, 0, 0, 0),
                emptyList(), emptyList(),
            )
            assertEquals(LocalDate(2026, 11, 23), board.observeActiveWeekStart().first())
            assertTrue(catchUp(db, clock)().isEmpty())
            clock.instant = Instant.parse("2026-11-30T12:00:00Z")
            assertEquals(1, catchUp(db, clock)().size)
        } finally {
            db.close()
        }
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

    @Test fun recurringCardMaterializesOncePerWeekWithIndependentId() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-26T12:00:00Z"))
        val db = inMemoryDatabase()
        try {
            val repo = repo(db, clock)
            val project = repo.seed()
            val source = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.first()
            assertEquals(true, repo.addChecklistItem(source.id, "Проверить"))
            assertEquals(true, repo.setCardWeeklyRecurrence(source.id, true))
            assertEquals(1, repo.materializeRecurringCards(LocalDate(2026, 11, 23)))
            assertEquals(0, repo.materializeRecurringCards(LocalDate(2026, 11, 23)))
            assertEquals(1, repo.materializeRecurringCards(LocalDate(2026, 11, 30)))
            val cards = assertNotNull(repo.observeBoard(project).first()).columns.first().cards
            val instances = cards.filter { it.id != source.id }
            assertEquals(2, instances.size)
            assertEquals(2, instances.map { it.id }.toSet().size)
            assertEquals(setOf("A"), instances.map { it.title }.toSet())
            assertEquals(listOf("Проверить"), instances.first().checklist.map { it.title })
            assertEquals(listOf(false), instances.first().checklist.map { it.isDone })
            assertEquals(true, repo.renameChecklistItem(source.id.let { sourceCard ->
                assertNotNull(repo.observeBoard(project).first()).columns.first().cards.first { it.id == sourceCard }.checklist.first().id
            }, "Шаблон изменён"))
            assertEquals(listOf("Проверить"), instances.first().checklist.map { it.title })
            assertEquals(1, db.boardDao().operationsFor(instances.first().id.value).count { it.action == "create" })
        } finally {
            db.close()
        }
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
        val firstSummary = assertNotNull(repo.observePendingWeekSummary().first())
        assertEquals(listOf("Проект"), firstSummary.projects.map { it.name })
        assertEquals(listOf("A" to 1), firstSummary.mostCarried.map { it.title to it.carryCount })
        repo.dismissWeekSummary(LocalDate.parse("2026-11-23"))
        val secondSummary = assertNotNull(repo.observePendingWeekSummary().first())
        assertEquals(listOf("A" to 2), secondSummary.mostCarried.map { it.title to it.carryCount })
        repo.dismissWeekSummary(LocalDate.parse("2026-11-30"))
        val thirdSummary = assertNotNull(repo.observePendingWeekSummary().first())
        assertEquals(listOf("A" to 3), thirdSummary.mostCarried.map { it.title to it.carryCount })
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

    @Test fun openBoardAndPeriodFlowsUpdateWhenBoundaryCloses() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-29T23:59:59Z"))
        val db = inMemoryDatabase()
        try {
            val repo = repo(db, clock)
            val project = repo.seed()
            val catchUp = catchUp(db, clock)
            catchUp()
            val before = LocalDate(2026, 11, 23)
            assertEquals(before, repo.observeActiveWeekStart().first())
            assertNull(repo.observePendingWeekSummary().first())

            val board = async(start = CoroutineStart.UNDISPATCHED) {
                repo.observeBoard(project).first { it?.columns?.first()?.cards?.size == 2 }
            }
            val week = async(start = CoroutineStart.UNDISPATCHED) {
                repo.observeActiveWeekStart().first { it != null && it != before }
            }
            val summary = async(start = CoroutineStart.UNDISPATCHED) {
                repo.observePendingWeekSummary().first { it != null }
            }
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            catchUp()

            assertEquals(listOf("A", "N"), assertNotNull(board.await()).columns.first().cards.map { it.title })
            assertEquals(LocalDate(2026, 11, 30), week.await())
            val notice = assertNotNull(summary.await())
            assertEquals(before, notice.weekStart)
            assertEquals(listOf(0, 1, 1), listOf(notice.archived, notice.carried, notice.raised))

            repo.dismissWeekSummary(before)
            assertNull(repo.observePendingWeekSummary().first())
            assertEquals(emptyList(), catchUp())
            assertNull(repo.observePendingWeekSummary().first())
        } finally {
            db.close()
        }
    }

    @Test fun pendingSummariesSurviveRestartAndAreDismissedInOrder() = runTest {
        val dir = Files.createTempDirectory("assister-week-summary")
        val path = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = path).setDriver(BundledSQLiteDriver()).build()
        val clock = MutableClock(Instant.parse("2026-11-26T12:00:00Z"))
        suspend fun withDatabase(block: suspend (AssisterDatabase) -> Unit) {
            val db = open()
            try {
                block(db)
            } finally {
                db.close()
            }
        }
        try {
            withDatabase { db ->
                val catchUp = catchUp(db, clock)
                catchUp()
                clock.instant = Instant.parse("2026-11-30T00:00:00Z")
                catchUp()
            }
            // Снимок данных W04: закрытая неделя есть, истории показа сводок ещё нет.
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn ->
                conn.createStatement().use { it.executeUpdate("DELETE FROM meta WHERE key = 'last_dismissed_week_summary'") }
            }
            withDatabase { db ->
                val repo = repo(db, clock)
                assertNull(repo.observePendingWeekSummary().first())
                clock.instant = Instant.parse("2026-12-16T09:00:00Z")
                assertEquals(2, catchUp(db, clock)().size)
                val first = LocalDate(2026, 11, 30)
                val second = LocalDate(2026, 12, 7)
                assertEquals(first, repo.observePendingWeekSummary().first()?.weekStart)
                repo.dismissWeekSummary(second)
                assertEquals(first, repo.observePendingWeekSummary().first()?.weekStart)
                repo.dismissWeekSummary(first)
            }
            withDatabase { db ->
                val repo = repo(db, clock)
                val second = LocalDate(2026, 12, 7)
                assertEquals(second, repo.observePendingWeekSummary().first()?.weekStart)
                repo.dismissWeekSummary(second)
                assertNull(repo.observePendingWeekSummary().first())
                assertEquals(emptyList(), catchUp(db, clock)())
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun observedPeriodUpdatesAfterClosureAndReflectsZone() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-29T23:59:50Z"))
        var zone: TimeZone = TimeZone.UTC
        val db = inMemoryDatabase()
        try {
            val repo = repo(db, clock)
            val catchUp = catchUp(db, clock)
            catchUp()
            val currentWeek = DefaultGetCurrentWeekUseCase(clock) { zone }
            val observe = DefaultObserveCurrentWeekUseCase(repo, currentWeek, { zone }, clock)
            val before = observe().first()
            assertEquals(LocalDate(2026, 11, 23), before.period.start)
            assertEquals(10.seconds, before.timeUntilClose)

            zone = TimeZone.of("Europe/Minsk")
            val changed = observe().first()
            assertEquals(Instant.parse("2026-11-29T21:00:00Z"), changed.period.closesAt)
            assertEquals(0.seconds, changed.timeUntilClose)

            zone = TimeZone.UTC
            val next = async(start = CoroutineStart.UNDISPATCHED) {
                observe().first { it.period.start == LocalDate(2026, 11, 30) }
            }
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            catchUp()
            assertEquals(LocalDate(2026, 11, 30), next.await().period.start)
        } finally {
            db.close()
        }
    }

    @Test fun migrationRestoresAvailableDetailsForPendingSummary() = runTest {
        val dir = Files.createTempDirectory("assister-summary-migration")
        val path = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = path)
            .addMigrations(*app.assister.core.database.AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
        val clock = MutableClock(Instant.parse("2026-11-26T12:00:00Z"))
        try {
            var db = open()
            repo(db, clock).seed()
            catchUp(db, clock)()
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            catchUp(db, clock)()
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("DROP TABLE week_summary_cards")
                    sql.execute("DROP TABLE IF EXISTS sync_queue")
                    sql.execute("PRAGMA user_version = 10")
                }
            }
            db = open()
            try {
                val summary = assertNotNull(repo(db, clock).observePendingWeekSummary().first())
                assertEquals(listOf("Проект"), summary.projects.map { it.name })
                assertEquals(listOf("A" to 1), summary.mostCarried.map { it.title to it.carryCount })
            } finally {
                db.close()
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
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
