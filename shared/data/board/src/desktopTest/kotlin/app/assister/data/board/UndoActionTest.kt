package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.*
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.UndoKind
import app.assister.domain.api.model.UndoResult
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.datetime.LocalDate

class UndoActionTest {
    @Test fun commandCreationStoresDeadlineAndUndoForBoardAndInbox() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val current = assertNotNull(repo.observeBoard(project).first()).columns.first()
            val boardCard = assertNotNull(repo.addCommandCard(current.id, "Срок", LocalDate(2026, 12, 4), CardSource.Voice))
            assertEquals(UndoKind.Create, assertNotNull(repo.observeLatestUndo().first()).kind)
            assertEquals(LocalDate(2026, 12, 4), assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().deadline)
            assertTrue(db.boardDao().operationsFor(boardCard.id.value).any { it.field == "deadline" && it.value == "2026-12-04" })
            assertEquals(UndoResult.Applied, repo.undoAction(boardCard.undoId))
            assertTrue(assertNotNull(repo.observeBoard(project).first()).columns.first().cards.isEmpty())

            val inboxCard = assertNotNull(repo.addCommandInboxCard("Во входящие", null, CardSource.Manual))
            assertEquals(UndoKind.Create, assertNotNull(repo.observeLatestUndo().first()).kind)
            assertEquals(UndoResult.Applied, repo.undoAction(inboxCard.undoId))
            assertTrue(repo.observeInbox().first().isEmpty())
        } finally { db.close() }
    }

    @Test fun migrateVersionSevenAndRestoreMoveStatusAndDeletionAcrossRestart() = runTest {
        val dir = Files.createTempDirectory("assister-undo-migration")
        val file = dir.resolve("db")
        try {
            val schema = Json.parseToJsonElement(Files.readString(Path.of(System.getProperty("assister.schemaV7")))).jsonObject.getValue("database").jsonObject
            DriverManager.getConnection("jdbc:sqlite:$file").use { conn -> conn.createStatement().use { sql ->
                for (entity in schema.getValue("entities").jsonArray) {
                    val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                    fun run(template: String) { sql.execute(template.replace("\${TABLE_NAME}", table)) }
                    run(entity.jsonObject.getValue("createSql").jsonPrimitive.content)
                    entity.jsonObject["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
                }
                schema.getValue("setupQueries").jsonArray.forEach { sql.execute(it.jsonPrimitive.content) }
                sql.execute("PRAGMA user_version = 7")
                sql.execute("INSERT INTO projects (id,name,sort_key,is_pinned,color,created_at,updated_at,deleted_at,archived_at) VALUES ('p','Проект','a',0,'green',1,1,NULL,NULL)")
                sql.execute("INSERT INTO board_columns VALUES ('a','p','Текущая','current_week','a',1,1,NULL),('b','p','Следующая','next_week','b',1,1,NULL)")
                sql.execute("INSERT INTO cards VALUES ('c','a','Карточка','Описание','a',1,123,'2026-12-01',2,NULL,1,1,NULL),('other','a','Другая','','b',0,NULL,NULL,0,NULL,1,1,NULL)")
                sql.execute("INSERT INTO checklist_items VALUES ('item','c','Пункт','a',1,1,1,NULL)")
                sql.execute("INSERT INTO card_comments VALUES ('comment','c','Текст','local',1,1,NULL)")
            } }
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            var board = assertNotNull(repo.observeBoard(ProjectId("p")).first())
            val card = board.columns[0].cards[0]
            assertEquals("Описание", card.description); assertEquals("Пункт", card.checklist.single().title)
            assertTrue(repo.moveCard(card.id, board.columns[1].id, null))
            val move = assertNotNull(repo.observeLatestUndo().first()); assertEquals(UndoKind.Move, move.kind)
            assertTrue(repo.setCardTitle(card.id, "Обновлено")) // Независимая правка не мешает отмене позиции.
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val reopened = assertNotNull(repo.observeLatestUndo().first())
            assertEquals(move.copy(cardTitle = "Обновлено"), reopened) // Уведомление показывает текущее название.
            assertEquals(UndoResult.Applied, repo.undoAction(move.id)); assertEquals(UndoResult.AlreadyUndone, repo.undoAction(move.id))
            board = assertNotNull(repo.observeBoard(ProjectId("p")).first())
            assertEquals(listOf("c", "other"), board.columns[0].cards.map { it.id.value })
            assertEquals("Обновлено", board.columns[0].cards.first().title)
            assertEquals("Текст", board.columns[0].cards.first().comments.single().text)
            assertTrue(repo.setCardDone(card.id, false))
            val status = assertNotNull(repo.observeLatestUndo().first()); assertEquals(UndoKind.Status, status.kind)
            assertEquals(UndoResult.Applied, repo.undoAction(status.id))
            assertTrue(assertNotNull(repo.observeBoard(ProjectId("p")).first()).columns[0].cards.first().isDone)
            assertTrue(db.boardDao().operationsFor("c").any { it.field == "done_at" && it.value == "123" })
            assertTrue(repo.deleteCard(card.id))
            val deletion = assertNotNull(repo.observeLatestUndo().first()); assertEquals(UndoKind.Delete, deletion.kind)
            assertTrue(assertNotNull(repo.observeBoard(ProjectId("p")).first()).columns[0].cards.none { it.id == card.id })
            assertEquals(UndoResult.Applied, repo.undoAction(deletion.id)); assertEquals(UndoResult.AlreadyUndone, repo.undoAction(deletion.id))
            val restored = assertNotNull(repo.observeBoard(ProjectId("p")).first()).columns[0].cards.first()
            assertEquals(card.id, restored.id); assertEquals("Описание", restored.description); assertEquals("Пункт", restored.checklist.single().title)
            assertTrue(restored.isDone)
            assertTrue(db.boardDao().operationsFor("c").any { it.field == "deleted_at" && it.value == null })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { conn -> conn.createStatement().use { sql -> sql.executeQuery("SELECT done_at FROM cards WHERE id='c'").use { rs -> assertTrue(rs.next()); assertEquals(123, rs.getLong(1)) } } }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun conflictsRepeatedCallsAndVoiceCreationAreHandled() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val board = assertNotNull(repo.observeBoard(project).first())
            val a = board.columns[0].id; val b = board.columns[1].id
            repo.addCard(a, "Задача")
            val card = assertNotNull(repo.observeBoard(project).first()).columns[0].cards.single().id
            assertTrue(repo.setCardDone(card, true)); val original = assertNotNull(repo.observeLatestUndo().first())
            assertTrue(repo.setCardDone(card, false)); assertTrue(repo.setCardDone(card, true))
            assertIs<UndoResult.Conflict>(repo.undoAction(original.id)) // Возврат прежнего значения не скрывает последующую правку.
            assertTrue(repo.moveCard(card, b, null)); val move = assertNotNull(repo.observeLatestUndo().first())
            repo.addCard(a, "Занимает прежнюю позицию")
            // Новая карточка заняла единственную прежнюю позицию.
            val other = assertNotNull(repo.observeBoard(project).first()).columns[0].cards.single().id
            assertIs<UndoResult.Conflict>(repo.undoAction(move.id))
            assertTrue(repo.deleteCard(other))
            val results = (1..2).map { async { repo.undoAction(move.id) } }.awaitAll()
            assertEquals(1, results.count { it == UndoResult.Applied }); assertEquals(1, results.count { it == UndoResult.AlreadyUndone })
            val voice = assertNotNull(repo.addVoiceCard(a, "Голосом"))
            val creation = assertNotNull(repo.observeLatestUndo().first()); assertEquals(UndoKind.VoiceCreate, creation.kind)
            assertEquals(UndoResult.Applied, repo.undoAction(creation.id))
            assertTrue(assertNotNull(repo.observeBoard(project).first()).columns[0].cards.none { it.id == voice })
            val edited = assertNotNull(repo.addVoiceCard(a, "Другая"))
            val editAction = assertNotNull(repo.observeLatestUndo().first())
            assertTrue(repo.setCardTitle(edited, "Изменена"))
            assertIs<UndoResult.Conflict>(repo.undoAction(editAction.id))
            val withChild = assertNotNull(repo.addVoiceCard(a, "С пунктом"))
            val childAction = assertNotNull(repo.observeLatestUndo().first())
            assertTrue(repo.addChecklistItem(withChild, "Пункт"))
            assertIs<UndoResult.Conflict>(repo.undoAction(childAction.id))
            assertFalse(repo.addVoiceCard(a, " ") != null)
        } finally { db.close() }
    }

    @Test fun unavailableOldColumnDoesNotChangeCard() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            repo.addColumn(project, "Временная")
            var board = assertNotNull(repo.observeBoard(project).first())
            val custom = board.columns.last().id
            repo.addCard(custom, "Задача")
            board = assertNotNull(repo.observeBoard(project).first())
            val card = board.columns.last().cards.single().id
            val target = board.columns.first().id
            assertTrue(repo.moveCard(card, target, null))
            val action = assertNotNull(repo.observeLatestUndo().first())
            assertTrue(repo.deleteCustomColumn(custom))
            assertIs<UndoResult.Unavailable>(repo.undoAction(action.id))
            assertEquals(card, assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id)
        } finally { db.close() }
    }

    @Test fun undoRollsBackIfJournalWriteFails() = runTest {
        val dir = Files.createTempDirectory("assister-undo-rollback")
        val path = dir.resolve("db").toString()
        try {
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = path).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val col = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(col, "Задача")
            val card = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
            assertTrue(repo.setCardDone(card, true)); val action = assertNotNull(repo.observeLatestUndo().first()); db.close()
            DriverManager.getConnection("jdbc:sqlite:$path").use { conn -> conn.createStatement().use { it.execute("CREATE TRIGGER fail_undo BEFORE INSERT ON operations WHEN NEW.field = 'done_at' BEGIN SELECT RAISE(ABORT, 'journal failure'); END") } }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(Instant.parse("2026-11-29T12:00:00Z")), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFailsWith<Exception> { repo.undoAction(action.id) }
            assertTrue(assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().isDone)
            assertEquals(action, repo.observeLatestUndo().first()); db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
