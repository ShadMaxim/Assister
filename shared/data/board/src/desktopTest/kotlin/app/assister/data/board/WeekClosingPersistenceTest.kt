package app.assister.data.board

import app.assister.core.database.AssisterMigrations
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.ClosedWeekProjectEntity
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.UndoKind
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class WeekClosingPersistenceTest {
    private val week1 = LocalDate(2026, 11, 23)
    private val week2 = LocalDate(2026, 11, 30)

    private var deletedCard = ""

    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    private fun open(path: String) = Room.databaseBuilder<AssisterDatabase>(name = path)
        .addMigrations(*AssisterMigrations.toTypedArray())
        .setDriver(BundledSQLiteDriver()).build()

    private fun repo(db: AssisterDatabase, clock: Clock) =
        RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())

    private fun useCase(repo: RoomBoardRepository, clock: Clock, zone: TimeZone = TimeZone.UTC) =
        DefaultCloseWeekUseCase(repo, clock) { zone }

    private suspend fun RoomBoardRepository.board(id: ProjectId): Board = assertNotNull(observeBoard(id).first())
    private fun Board.titles(index: Int) = columns[index].cards.map { it.title }

    /** Проект: «Текущая» — A (дедлайн, чек-лист), B выполнена, D удалена; «Следующая» — N1, N2; «Позже» — L, LD выполнена. */
    private suspend fun RoomBoardRepository.seed(): ProjectId {
        val project = createProject("Проект")
        val (current, next, later) = board(project).columns.map { it.id }
        listOf("A", "B", "D").forEach { addCard(current, it) }
        listOf("N1", "N2").forEach { addCard(next, it) }
        listOf("L", "LD").forEach { addCard(later, it) }
        val cards = board(project).columns.flatMap { it.cards }.associateBy { it.title }
        assertTrue(setCardDeadline(cards.getValue("A").id, LocalDate(2026, 12, 3)))
        assertTrue(addChecklistItem(cards.getValue("A").id, "Пункт"))
        deletedCard = cards.getValue("D").id.value
        assertTrue(deleteCard(cards.getValue("D").id))
        assertTrue(setCardDone(cards.getValue("B").id, true))
        assertTrue(setCardDone(cards.getValue("LD").id, true))
        return project
    }

    @Test fun serverSummaryRespectsTrackingAndDismissalAcrossRestart() = runTest {
        val dir = Files.createTempDirectory("assister-y13")
        val file = dir.resolve("db").toString()
        val clock = FixedClock(Instant.parse("2026-12-14T00:00:00Z"))
        try {
            var db = open(file)
            val server = app.assister.core.database.entity.ClosedWeekEntity(week1.toString(), 1, 2, 1, 0)
            try {
                val cloud = db.repo()
                cloud.weekTrackingStart(week1)
                val dao = db.boardDao()
                dao.confirmWeek(server.copy(weekStart = "2026-11-16"), emptyList(), emptyList())
                assertNull(cloud.observePendingWeekSummary().first())
                dao.confirmWeek(server, emptyList(), emptyList())
                val first = assertNotNull(cloud.observePendingWeekSummary().first())
                assertTrue(first.cloud && first.confirmed)
                cloud.dismissWeekSummary(week1)
                cloud.seed()
                useCase(cloud, clock)(week2)
                val pending = assertNotNull(cloud.observePendingWeekSummary().first())
                assertTrue(pending.cloud && !pending.confirmed)
                assertTrue(pending.mostCarried.isNotEmpty())
                val actual = server.copy(weekStart = week2.toString(), archivedCount = 8)
                dao.confirmWeek(actual, emptyList(), emptyList())
                val confirmed = assertNotNull(cloud.observePendingWeekSummary().first())
                assertTrue(confirmed.confirmed)
                assertEquals(8, confirmed.archived)
                assertTrue(confirmed.projects.isEmpty() && confirmed.mostCarried.isEmpty())
                cloud.dismissWeekSummary(week2)
                val third = LocalDate(2026, 12, 7)
                useCase(cloud, clock)(third)
                cloud.dismissWeekSummary(third)
                dao.confirmWeek(server.copy(weekStart = third.toString()), emptyList(), emptyList())
                assertNull(cloud.observePendingWeekSummary().first())
            } finally { db.close() }
            db = open(file)
            try {
                assertNull(db.repo().observePendingWeekSummary().first())
            } finally { db.close() }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun version21PreservesLocalHistoryAndOfflineWeeksSurviveRestart() = runTest {
        val dir = Files.createTempDirectory("assister-y12")
        val file = dir.resolve("db").toString()
        val clock = FixedClock(Instant.parse("2026-12-14T00:00:00Z"))
        try {
            var db = open(file)
            val project = repo(db, clock).seed()
            useCase(repo(db, clock), clock)(week1)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("INSERT INTO meta(key,value) VALUES ('sync.download_revision','42')")
                    sql.execute("ALTER TABLE closed_weeks DROP COLUMN confirmed")
                    sql.execute("PRAGMA user_version = 21")
                }
            }
            db = open(file)
            val third = LocalDate(2026, 12, 7)
            try {
                assertNull(db.boardDao().meta("sync.download_revision"))
                assertTrue(assertNotNull(db.boardDao().closedWeek(week1.toString())).confirmed)
                val close = useCase(db.repo(), clock)
                assertIs<CloseWeekResult.Closed>(close(week2))
                assertIs<CloseWeekResult.Closed>(close(third))
                assertEquals(0, db.syncQueueDao().countState(AccountA, WorkspaceA, "pending"))
            } finally { db.close() }
            db = open(file)
            try {
                for (week in listOf(week2, third)) {
                    assertEquals(false, db.boardDao().closedWeek(week.toString())?.confirmed)
                    assertEquals(CloseWeekResult.AlreadyClosed, useCase(db.repo(), clock)(week))
                }
                val current = db.repo().board(project).columns.first().cards
                assertEquals(3, current.single { it.title == "A" }.carryCount)
            } finally { db.close() }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun closesAtomicallyKeepsDataAcrossRestartAndCountsConsecutiveCarries() = runTest {
        val dir = Files.createTempDirectory("assister-week-closing")
        val path = dir.resolve("db").toString()
        try {
            val clock = MutableClock(Instant.parse("2026-11-27T12:00:00Z"))
            var db = open(path)
            var repo = repo(db, clock)
            val project = repo.seed()
            val archivedProject = repo.createProject("Архивный")
            repo.addCard(repo.board(archivedProject).columns[0].id, "X")
            val x = repo.board(archivedProject).columns[0].cards.single().id
            repo.archiveProject(archivedProject)
            val deletedProject = repo.createProject("Удалённый")
            repo.addCard(repo.board(deletedProject).columns[0].id, "Y")
            repo.archiveProject(deletedProject); assertTrue(repo.deleteArchivedProject(deletedProject))
            val before = repo.board(project).columns.flatMap { it.cards }.associateBy { it.title }
            val undo = assertNotNull(repo.observeLatestUndo().first())

            assertEquals(CloseWeekResult.BoundaryNotReached, useCase(repo, clock)(week1))
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            val closed = assertIs<CloseWeekResult.Closed>(useCase(repo, clock)(week1)).summary
            assertEquals(2, closed.archived); assertEquals(2, closed.carried); assertEquals(2, closed.raised)
            assertEquals(listOf(project, archivedProject), closed.byProject.map { it.projectId })

            // Отмена для карточки, которую изменило закрытие, недоступна; удаление D закрытие не трогало.
            assertEquals(UndoKind.Delete, assertNotNull(repo.observeLatestUndo().first()).kind)
            assertEquals(UndoResult.Conflict("Карточка или её прежнее место изменились после действия."), repo.undoAction(undo.id))

            db.close(); db = open(path); repo = repo(db, clock)
            val board = repo.board(project)
            assertEquals(listOf("A", "N1", "N2"), board.titles(0))
            assertEquals(emptyList(), board.titles(1))
            assertEquals(listOf("L"), board.titles(2))
            val a = board.columns[0].cards[0]
            assertEquals(LocalDate(2026, 12, 3), a.deadline); assertEquals("Пункт", a.checklist.single().title)
            val dao = db.boardDao()
            assertEquals(listOf("1"), dao.operationsFor(before.getValue("A").id.value).filter { it.field == "carry_count" }.map { it.value })
            assertTrue(dao.operationsFor(before.getValue("B").id.value).any { it.field == "archived_week_start" && it.value == "2026-11-23" })
            assertTrue(dao.operationsFor(before.getValue("N1").id.value).any { it.field == "column_id" && it.value == board.columns[0].id.value })
            assertTrue(dao.operationsFor(deletedCard).none { it.field == "archived_week_start" || it.field == "carry_count" })
            assertEquals(listOf("create"), dao.operationsFor("2026-11-23").map { it.action })
            val row = assertNotNull(dao.closedWeek("2026-11-23"))
            assertEquals(listOf(2, 2, 2, 0), listOf(row.archivedCount, row.carriedCount, row.raisedCount, row.inboxArchived))
            assertEquals("[\"${before.getValue("A").id.value}\",\"${x.value}\"]", row.mostCarried)
            assertEquals(
                listOf(ClosedWeekProjectEntity("2026-11-23", project.value, 2, 1, 2), ClosedWeekProjectEntity("2026-11-23", archivedProject.value, 0, 1, 0)).sortedBy { it.projectId },
                dao.closedWeekProjects("2026-11-23"),
            )

            // Следующая граница: все три открытые карточки переносятся, A — во второй раз.
            clock.instant = Instant.parse("2026-12-07T00:00:00Z")
            val second = assertIs<CloseWeekResult.Closed>(useCase(repo, clock)(week2)).summary
            assertEquals(listOf(before.getValue("A").id, x), second.mostCarried)
            assertEquals(listOf("A", "N1", "N2"), repo.board(project).titles(0))
            assertEquals("[\"${before.getValue("A").id.value}\",\"${x.value}\"]", assertNotNull(dao.closedWeek("2026-11-30")).mostCarried)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun migrationPreservesPreviouslyArchivedCardsAndTheirAvailableOrder() = runTest {
        val dir = Files.createTempDirectory("assister-archive-migration")
        val path = dir.resolve("db").toString()
        try {
            val clock = MutableClock(Instant.parse("2026-11-27T12:00:00Z"))
            var db = open(path)
            val project = repo(db, clock).seed()
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            useCase(repo(db, clock), clock)(week1)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("DROP TABLE week_summary_cards")
                    sql.execute("ALTER TABLE cards DROP COLUMN archived_sort_key")
                    sql.execute("DROP TABLE IF EXISTS sync_queue")
                    sql.execute("PRAGMA user_version = 9")
                }
            }
            db = open(path)
            try {
                val archived = repo(db, clock).observeArchivedWeekCards(project, week1).first()
                assertEquals(listOf("B", "LD"), archived.map { it.title })
                assertEquals(2, repo(db, clock).observeArchivedWeeks(project).first().single().archived)
            } finally {
                db.close()
            }
            DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("UPDATE cards SET deleted_at = 1 WHERE archived_week_start = '2026-11-23'")
                }
            }
            db = open(path)
            try {
                assertEquals(emptyList(), repo(db, clock).observeArchivedWeeks(project).first())
                assertEquals(emptyList(), repo(db, clock).observeArchivedWeekCards(project, week1).first())
            } finally {
                db.close()
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun archivedWeeksExposeProjectCardsAndSurviveProjectArchival() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-27T12:00:00Z"))
        val db = inMemoryDatabase()
        try {
            val repo = repo(db, clock)
            val project = repo.seed()
            val emptyProject = repo.createProject("Пустой")
            assertEquals(emptyList(), repo.observeArchivedWeeks(project).first())
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            useCase(repo, clock)(week1)
            val week = repo.observeArchivedWeeks(project).first().single()
            assertEquals(week1, week.start)
            assertEquals(LocalDate(2026, 11, 29), week.end)
            assertEquals(listOf(2, 1, 2), listOf(week.archived, week.carried, week.raised))
            val cards = repo.observeArchivedWeekCards(project, week1).first()
            assertEquals(setOf("B", "LD"), cards.map { it.title }.toSet())
            assertEquals(emptyList(), repo.observeArchivedWeeks(emptyProject).first())
            repo.archiveProject(project)
            assertEquals(week, repo.observeArchivedWeeks(project).first().single())
            assertEquals(cards, repo.observeArchivedWeekCards(project, week1).first())
        } finally {
            db.close()
        }
    }

    @Test fun repeatedAndParallelCallsCloseOnce() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-30T08:00:00Z"))
        val db = inMemoryDatabase()
        val repo = repo(db, clock)
        val project = repo.seed()
        val results = List(2) { async { useCase(repo, clock)(week1) } }.awaitAll()
        assertEquals(1, results.count { it is CloseWeekResult.Closed }, results.toString())
        assertEquals(1, results.count { it == CloseWeekResult.AlreadyClosed })
        val board = repo.board(project)
        val ops = board.columns.flatMap { it.cards }.sumOf { db.boardDao().operationsFor(it.id.value).size }
        assertEquals(CloseWeekResult.AlreadyClosed, useCase(repo, clock)(week1))
        assertEquals(board, repo.board(project))
        assertEquals(ops, board.columns.flatMap { it.cards }.sumOf { db.boardDao().operationsFor(it.id.value).size })
        assertEquals(1, db.boardDao().operationsFor("2026-11-23").size)
        db.close()
    }

    @Test fun journalFailureLeavesEverythingUnchanged() = runTest {
        val dir = Files.createTempDirectory("assister-week-rollback")
        val path = dir.resolve("db").toString()
        try {
            val clock = MutableClock(Instant.parse("2026-11-30T08:00:00Z"))
            var db = open(path)
            val project = repo(db, clock).seed()
            val before = repo(db, clock).board(project)
            val undo = repo(db, clock).observeLatestUndo().first()
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.createStatement().use { it.execute("CREATE TRIGGER fail_week BEFORE INSERT ON operations WHEN NEW.entity_type = 'week' BEGIN SELECT RAISE(ABORT, 'journal failure'); END") } }
            db = open(path)
            val repo = repo(db, clock)
            assertFailsWith<Exception> { useCase(repo, clock)(week1) }
            assertEquals(before, repo.board(project))
            assertNull(db.boardDao().closedWeek("2026-11-23"))
            assertTrue(before.columns.flatMap { it.cards }.all { card -> db.boardDao().operationsFor(card.id.value).none { it.field == "carry_count" } })
            assertEquals(undo, repo.observeLatestUndo().first())
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun emptyWeekWritesZeroRow() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-30T08:00:00Z"))
        val db = inMemoryDatabase()
        val summary = assertIs<CloseWeekResult.Closed>(useCase(repo(db, clock), clock)(week1)).summary
        assertEquals(0, summary.archived + summary.carried + summary.raised)
        val row = assertNotNull(db.boardDao().closedWeek("2026-11-23"))
        assertEquals(listOf(0, 0, 0, 0), listOf(row.archivedCount, row.carriedCount, row.raisedCount, row.inboxArchived))
        assertEquals("[]", row.mostCarried)
        assertEquals(emptyList(), db.boardDao().closedWeekProjects("2026-11-23"))
        db.close()
    }

    @Test fun boundaryFollowsAccountZoneAcrossDaylightSavingAndRequiresMonday() = runTest {
        // Неделя с переходом на летнее время в Берлине: граница — 30 марта 00:00 CEST = 29 марта 22:00 UTC.
        val zone = TimeZone.of("Europe/Berlin")
        val clock = MutableClock(Instant.parse("2026-03-29T21:59:59Z"))
        val db = inMemoryDatabase()
        val repo = repo(db, clock)
        val week = LocalDate(2026, 3, 23)
        assertEquals(CloseWeekResult.BoundaryNotReached, useCase(repo, clock, zone)(week))
        assertNull(db.boardDao().closedWeek("2026-03-23"))
        clock.instant = Instant.parse("2026-03-29T22:00:00Z")
        assertIs<CloseWeekResult.Closed>(useCase(repo, clock, zone)(week))
        assertFailsWith<IllegalArgumentException> { useCase(repo, clock, zone)(LocalDate(2026, 3, 24)) }
        db.close()
    }

    @Test fun migratesVersionEightKeepingClosedWeeksAndCards() = runTest {
        val dir = Files.createTempDirectory("assister-week-migration")
        val file = dir.resolve("db")
        try {
            val schema = Json.parseToJsonElement(Files.readString(Path.of(System.getProperty("assister.schemaV8")))).jsonObject.getValue("database").jsonObject
            DriverManager.getConnection("jdbc:sqlite:$file").use { conn -> conn.createStatement().use { sql ->
                for (entity in schema.getValue("entities").jsonArray) {
                    val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                    fun run(template: String) { sql.execute(template.replace("\${TABLE_NAME}", table)) }
                    run(entity.jsonObject.getValue("createSql").jsonPrimitive.content)
                    entity.jsonObject["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
                }
                schema.getValue("setupQueries").jsonArray.forEach { sql.execute(it.jsonPrimitive.content) }
                sql.execute("DROP TABLE IF EXISTS sync_queue")
                sql.execute("PRAGMA user_version = 8")
                sql.execute("INSERT INTO projects (id,name,sort_key,is_pinned,color,created_at,updated_at,deleted_at,archived_at) VALUES ('p','Проект','a',0,'green',1,1,NULL,NULL)")
                sql.execute("INSERT INTO board_columns VALUES ('cur','p','Текущая','current_week','a',1,1,NULL),('next','p','Следующая','next_week','b',1,1,NULL)")
                sql.execute("INSERT INTO cards VALUES ('old','cur','Старая','','a',1,5,NULL,0,'2026-11-16',1,1,NULL),('c','cur','Карточка','','b',0,NULL,'2026-12-01',3,NULL,1,1,NULL),('n','next','Следующая','','a',0,NULL,NULL,0,NULL,1,1,NULL)")
                sql.execute("INSERT INTO closed_weeks VALUES ('2026-11-16',10,1,1,0)")
            } }
            val clock = MutableClock(Instant.parse("2026-11-30T08:00:00Z"))
            val db = open(file.toString())
            val dao = db.boardDao()
            val old = assertNotNull(dao.closedWeek("2026-11-16"))
            assertEquals(listOf(1, 1, 0, 0, 10), listOf(old.archivedCount, old.carriedCount, old.raisedCount, old.inboxArchived, old.closedAt.toInt()))
            assertEquals("[]", old.mostCarried)
            val repo = repo(db, clock)
            assertEquals(CloseWeekResult.AlreadyClosed, useCase(repo, clock)(LocalDate(2026, 11, 16)))
            val summary = assertIs<CloseWeekResult.Closed>(useCase(repo, clock)(week1)).summary
            assertEquals(listOf("c"), summary.mostCarried.map { it.value })
            val board = repo.board(ProjectId("p"))
            assertEquals(listOf("Карточка", "Следующая"), board.titles(0))
            // Карточка из прошлого архива остаётся на месте; поднятая встаёт после всех ключей колонки.
            assertTrue(dao.operationsFor("n").single { it.field == "sort_key" }.value!! > "b")
            assertEquals("[\"c\"]", assertNotNull(dao.closedWeek("2026-11-23")).mostCarried)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
