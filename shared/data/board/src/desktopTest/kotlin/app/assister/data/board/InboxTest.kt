package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.Migration11To12
import app.assister.core.database.Migration12To13
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.model.InboxDeadlineChange
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.impl.usecase.DefaultAddInboxCardUseCase
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import app.assister.domain.impl.usecase.DefaultMoveInboxCardUseCase
import app.assister.domain.impl.usecase.DefaultSetInboxCardDeadlineUseCase
import app.assister.domain.impl.usecase.DefaultObserveMyWeekUseCase
import app.assister.domain.impl.usecase.DefaultObserveWeekForecastUseCase
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class InboxTest {
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    private fun open(path: String) = Room.databaseBuilder<AssisterDatabase>(name = path)
        .addMigrations(*app.assister.core.database.AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
    private fun repo(db: AssisterDatabase, clock: Clock) =
        RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
    private suspend fun RoomBoardRepository.board(id: ProjectId): Board = assertNotNull(observeBoard(id).first())

    @Test fun manualAndVoiceEntriesSurviveRestartAndStayOutOfProjects() = runTest {
        val dir = Files.createTempDirectory("assister-inbox")
        val path = dir.resolve("db").toString()
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            var db = open(path)
            var repo = repo(db, clock)
            val add = DefaultAddInboxCardUseCase(repo)
            assertNull(add("   ", CardSource.Manual))
            val manual = assertNotNull(add(" Купить батарейки ", CardSource.Manual))
            clock.instant = Instant.parse("2026-11-26T10:05:00Z")
            val voice = assertNotNull(add("Позвонить врачу", CardSource.Voice))
            assertTrue(repo.setCardDone(voice, true))

            val ops = db.boardDao().operationsFor(voice.value)
            assertEquals("voice", ops.single { it.field == "source" }.value)
            assertEquals(listOf("create", "set", "set", "set"), ops.map { it.action }.sorted())
            assertEquals(setOf("sort_key", "source", "is_done"), ops.mapNotNull { it.field }.toSet())

            db.close(); db = open(path); repo = repo(db, clock)
            val inbox = repo.observeInbox().first()
            assertEquals(listOf("Купить батарейки", "Позвонить врачу"), inbox.map { it.title })
            assertEquals(listOf(CardSource.Manual, CardSource.Voice), inbox.map { it.source })
            assertEquals(listOf(false, true), inbox.map { it.isDone })
            assertEquals(Instant.parse("2026-11-26T10:00:00Z"), inbox.first().createdAt)
            assertEquals(manual, inbox.first().id)

            // Карточки «Входящих» не видны в проектах и «Моей неделе».
            val project = repo.createProject("Проект")
            repo.addCard(repo.board(project).columns[0].id, "На доске")
            assertEquals(listOf("На доске"), repo.board(project).columns.flatMap { it.cards }.map { it.title })
            assertEquals(listOf("На доске"), DefaultObserveMyWeekUseCase(repo)().first().flatMap { group -> group.cards.map { it.title } })
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun closingKeepsOpenInboxAndArchivesDoneMatchingForecast() = runTest {
        val dir = Files.createTempDirectory("assister-inbox-closing")
        val db = open(dir.resolve("db").toString())
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            val repo = repo(db, clock)
            val open = assertNotNull(repo.addInboxCard("Открытая", CardSource.Manual))
            val done = assertNotNull(repo.addInboxCard("Выполненная", CardSource.Voice))
            assertTrue(repo.setCardDone(done, true))
            val project = repo.createProject("Проект")
            repo.addCard(repo.board(project).columns[0].id, "Задача")

            val week = CurrentWeekState(WeekPeriod(48, LocalDate(2026, 11, 23), LocalDate(2026, 11, 29), Instant.parse("2026-11-30T00:00:00Z")), 3.days)
            val forecast = DefaultObserveWeekForecastUseCase(repo) { flowOf(week) }().first().summary
            assertEquals(1, forecast.inboxArchived)

            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            val actual = assertIs<CloseWeekResult.Closed>(DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(LocalDate(2026, 11, 23))).summary
            assertEquals(forecast, actual)
            assertEquals(1, actual.inboxArchived); assertEquals(1, actual.archived)

            assertEquals(listOf(open), repo.observeInbox().first().map { it.id })
            val archive = repo.observeInboxArchive().first()
            assertEquals(listOf(done), archive.map { it.id })
            assertEquals(LocalDate(2026, 11, 23), archive.single().archivedWeekStart)
            assertEquals(emptyList(), repo.observeArchivedWeekCards(project, LocalDate(2026, 11, 23)).first())
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun resolvesCardInPlaceAndUndoRestoresItsInboxOrder() = runTest {
        val dir = Files.createTempDirectory("assister-inbox-triage")
        val path = dir.resolve("db").toString()
        var db = open(path)
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            var repo = repo(db, clock)
            val neighbor = assertNotNull(repo.addInboxCard("Ранняя карточка", CardSource.Manual))
            val cardId = assertNotNull(repo.addInboxCard("Посмотреть доклад", CardSource.Voice))
            val project = repo.createProject("Assister")
            val (current, next) = repo.observeInboxColumns(project).first()
            val oldDeadline = LocalDate(2026, 12, 4)
            assertTrue(DefaultSetInboxCardDeadlineUseCase(repo)(cardId, oldDeadline))
            assertEquals(oldDeadline, repo.observeInbox().first().last().deadline)
            assertTrue(repo.board(project).columns.all { it.cards.isEmpty() })

            val initialMove = assertNotNull(repo.moveInboxCard(cardId, project, current.id, InboxDeadlineChange.Keep))
            assertTrue(repo.setCardDescription(cardId, "Описание"))
            assertTrue(repo.addCardComment(cardId, "Комментарий"))
            assertTrue(repo.addChecklistItem(cardId, "Пункт"))
            assertTrue(repo.setCardDone(cardId, true))
            val details = repo.board(project).columns.first().cards.single()
            assertEquals(oldDeadline, details.deadline)
            assertIs<UndoResult.Applied>(repo.undoAction(initialMove))
            repo.addCard(next.id, "Первая задача в колонке")

            val newDeadline = LocalDate(2026, 12, 5)
            val move = DefaultMoveInboxCardUseCase(repo)
            val results = List(2) { async { move(cardId, project, next.id, InboxDeadlineChange.Set(newDeadline)) } }.awaitAll()
            val undoId = results.filterNotNull().single()
            assertEquals(listOf(neighbor), repo.observeInbox().first().map { it.id })

            db.close()
            db = open(path)
            repo = repo(db, clock)
            val moved = repo.board(project).columns.first { it.id == next.id }.cards
            assertEquals(listOf("Первая задача в колонке", "Посмотреть доклад"), moved.map { it.title })
            assertEquals(details.copy(deadline = newDeadline, history = emptyList()), moved.last().copy(history = emptyList()))
            val journal = db.boardDao().operationsFor(cardId.value)
            assertEquals(1, journal.count { it.field == "column_id" && it.value == next.id.value })
            assertEquals(1, journal.count { it.field == "deadline" && it.value == newDeadline.toString() })

            val addedAfterMove = assertNotNull(repo.addInboxCard("Добавлена после переноса", CardSource.Manual))
            assertIs<UndoResult.Applied>(repo.undoAction(undoId))
            assertIs<UndoResult.AlreadyUndone>(repo.undoAction(undoId))
            val inbox = repo.observeInbox().first()
            assertEquals(listOf(neighbor, cardId, addedAfterMove), inbox.map { it.id })
            assertEquals(newDeadline, inbox[1].deadline)
            assertEquals(CardSource.Voice, inbox[1].source)
            assertEquals(clock.instant, inbox[1].doneAt)
            assertEquals(listOf("Первая задача в колонке"), repo.board(project).columns.first { it.id == next.id }.cards.map { it.title })
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun unavailableDestinationAndJournalFailureLeaveInboxAndDeadlineIntact() = runTest {
        val dir = Files.createTempDirectory("assister-inbox-triage-rollback")
        val path = dir.resolve("db").toString()
        var db = open(path)
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            var repo = repo(db, clock)
            val cardId = assertNotNull(repo.addInboxCard("Задача", CardSource.Manual))
            val project = repo.createProject("Открытый")
            val other = repo.createProject("Другой")
            val current = repo.observeInboxColumns(project).first().first()
            val archivedColumn = repo.observeInboxColumns(other).first().first()
            val past = LocalDate(2026, 12, 1)
            assertTrue(repo.setInboxCardDeadline(cardId, past))
            val change = InboxDeadlineChange.Set(LocalDate(2026, 12, 5))
            val before = db.boardDao().operationsFor(cardId.value)

            assertNull(repo.moveInboxCard(cardId, other, current.id, change))
            repo.archiveProject(other)
            assertEquals(emptyList(), repo.observeInboxColumns(other).first())
            assertNull(repo.moveInboxCard(cardId, other, archivedColumn.id, change))
            assertEquals(before, db.boardDao().operationsFor(cardId.value))

            db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("CREATE TRIGGER fail_inbox_move BEFORE INSERT ON undo_actions WHEN NEW.kind = 'move' BEGIN SELECT RAISE(ABORT, 'undo failure'); END")
                }
            }
            db = open(path)
            repo = repo(db, clock)
            assertFails { repo.moveInboxCard(cardId, project, current.id, change) }
            assertEquals(past, repo.observeInbox().first().single().deadline)
            assertTrue(repo.board(project).columns.all { it.cards.isEmpty() })
            assertEquals(before, db.boardDao().operationsFor(cardId.value))
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun inboxArchiveReturnsOnlyItsOwnCardsAndKeepsHistoryAfterRestart() = runTest {
        val dir = Files.createTempDirectory("assister-inbox-archive")
        val path = dir.resolve("db").toString()
        var db = open(path)
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            var repo = repo(db, clock)
            val card = assertNotNull(repo.addInboxCard("Входящая", CardSource.Voice))
            val deadline = LocalDate(2026, 12, 4)
            assertTrue(repo.setInboxCardDeadline(card, deadline))
            assertTrue(repo.setCardDone(card, true))
            val project = repo.createProject("Проект")
            val column = repo.board(project).columns.first()
            repo.addCard(column.id, "Карточка проекта")
            assertTrue(repo.setCardDone(repo.board(project).columns.first().cards.single().id, true))
            val week = LocalDate(2026, 11, 23)
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(week)

            assertEquals(listOf(week), repo.observeInboxArchivedWeeks().first().map { it.start })
            assertEquals(listOf(card), repo.observeInboxArchivedWeekCards(week).first().map { it.id })
            val before = db.boardDao().operationsFor(card.value)
            assertEquals(app.assister.domain.api.model.week.ReturnArchivedCardResult.Returned, repo.returnArchivedCard(card))
            assertEquals(app.assister.domain.api.model.week.ReturnArchivedCardResult.AlreadyReturned, repo.returnArchivedCard(card))
            assertTrue(repo.observeInboxArchivedWeeks().first().isEmpty())
            assertEquals(1, repo.observeArchivedWeekCards(project, week).first().size)
            db.close()
            db = open(path)
            repo = repo(db, clock)
            val restored = repo.observeInbox().first().single()
            assertEquals(card, restored.id)
            assertEquals(deadline, restored.deadline)
            assertEquals(CardSource.Voice, restored.source)
            assertEquals(false, restored.isDone)
            assertNull(restored.doneAt)
            val after = db.boardDao().operationsFor(card.value)
            assertTrue(after.containsAll(before))
            assertEquals(1, after.count { it.field == "archived_week_start" && it.value == null })
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    private val cardColumns = listOf("id", "column_id", "title", "description", "sort_key", "is_done", "done_at", "deadline",
        "carry_count", "archived_week_start", "created_at", "updated_at", "deleted_at", "archived_sort_key")

    /** Все строки cards по колонкам схемы v11 (и источник, если нужен) — для сравнения до и после миграции. */
    private fun cardRows(path: String, withSource: Boolean = false): List<List<String?>> =
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            val columns = if (withSource) cardColumns + "source" else cardColumns
            connection.createStatement().use { sql ->
                val rows = sql.executeQuery("SELECT ${columns.joinToString()} FROM cards ORDER BY id")
                buildList { while (rows.next()) add(columns.map { rows.getString(it) }) }
            }
        }

    @Test fun migrationKeepsEveryCardFieldAndMarksSourceManual() = runTest {
        val dir = Files.createTempDirectory("assister-inbox-migration")
        val path = dir.resolve("db").toString()
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            var db = open(path)
            val repo = repo(db, clock)
            val project = repo.createProject("Проект")
            val (current, next) = repo.board(project).columns.map { it.id }
            listOf("A", "B").forEach { repo.addCard(current, it) }
            repo.addCard(next, "C")
            val a = repo.board(project).columns[0].cards.first().id
            assertTrue(repo.setCardDeadline(a, LocalDate(2026, 12, 4)))
            assertTrue(repo.setCardDone(a, true))
            assertTrue(repo.addCardComment(a, "Комментарий"))
            assertTrue(repo.addChecklistItem(a, "Пункт"))
            db.close()
            val before = cardRows(path)

            // Возвращаем таблицу cards к схеме v11: обязательная колонка и без источника.
            DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("CREATE TABLE cards_old (`id` TEXT NOT NULL, `column_id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `sort_key` TEXT NOT NULL, `is_done` INTEGER NOT NULL, `done_at` INTEGER, `deadline` TEXT, `carry_count` INTEGER NOT NULL, `archived_week_start` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `deleted_at` INTEGER, `archived_sort_key` TEXT, PRIMARY KEY(`id`))")
                    sql.execute("INSERT INTO cards_old SELECT id, column_id, title, description, sort_key, is_done, done_at, deadline, carry_count, archived_week_start, created_at, updated_at, deleted_at, archived_sort_key FROM cards")
                    sql.execute("DROP TABLE cards")
                    sql.execute("ALTER TABLE cards_old RENAME TO cards")
                    sql.execute("CREATE INDEX `index_cards_column_id` ON `cards` (`column_id`)")
                    sql.execute("CREATE INDEX `index_cards_archived_week_start` ON `cards` (`archived_week_start`)")
                    sql.execute("DROP TABLE IF EXISTS sync_queue")
                    sql.execute("PRAGMA user_version = 11")
                }
            }

            db = open(path)
            db.boardDao().meta("week_tracking_start") // открытие базы выполняет миграцию
            db.close()
            assertEquals(before, cardRows(path, withSource = false))
            assertEquals(setOf("manual"), cardRows(path, withSource = true).map { it.last() }.toSet())
            db = open(path)
            val migrated = repo(db, clock)
            assertEquals(listOf("A", "B"), migrated.board(project).columns[0].cards.map { it.title })
            assertEquals("Комментарий", migrated.board(project).columns[0].cards.first().comments.single().text)
            assertNotNull(migrated.addInboxCard("После миграции", CardSource.Manual))
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
