package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.*
import app.assister.core.database.entity.CardCommentEntity
import app.assister.domain.api.model.ProjectId
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class CommentMigrationTest {
    @Test fun migrationCommentsAndJournalSurviveMoveAndRestart() = runTest {
        val dir = Files.createTempDirectory("assister-comments")
        val file = dir.resolve("db")
        try {
            val schema = Json.parseToJsonElement(Files.readString(Path.of(System.getProperty("assister.schemaV6")))).jsonObject.getValue("database").jsonObject
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection -> connection.createStatement().use { sql ->
                for (entity in schema.getValue("entities").jsonArray) {
                    val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                    fun run(template: String) { sql.execute(template.replace("\${TABLE_NAME}", table)) }
                    run(entity.jsonObject.getValue("createSql").jsonPrimitive.content)
                    entity.jsonObject["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
                }
                schema.getValue("setupQueries").jsonArray.forEach { sql.execute(it.jsonPrimitive.content) }
                sql.execute("PRAGMA user_version = 6")
                sql.execute("INSERT INTO projects (id,name,sort_key,is_pinned,color,created_at,updated_at,deleted_at,archived_at) VALUES ('p','Проект','a',0,'green',1,1,NULL,NULL)")
                sql.execute("INSERT INTO board_columns VALUES ('a','p','Текущая','current_week','a',1,1,NULL),('b','p','Следующая','next_week','b',1,1,NULL)")
                sql.execute("INSERT INTO cards VALUES ('c','a','Карточка','Описание','a',0,NULL,NULL,0,NULL,1,1,NULL)")
                sql.execute("INSERT INTO checklist_items VALUES ('item','c','Пункт','a',1,1,1,NULL)")
                sql.execute("INSERT INTO card_links VALUES ('link','c','Документы','https://example.com','a',1,1,NULL)")
            } }
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            var board = assertNotNull(repo.observeBoard(ProjectId("p")).first())
            val card = board.columns.first().cards.single()
            assertEquals("Пункт", card.checklist.single().title); assertEquals("Документы", card.links.single().title)
            assertFalse(repo.addCardComment(card.id, "   "))
            assertTrue(db.commentDao().add(CardCommentEntity("b", "c", "Второй", "local", 2000, 2000, null)))
            assertTrue(db.commentDao().add(CardCommentEntity("a", "c", "Первый", "local", 1000, 1000, null)))
            assertTrue(repo.addCardComment(card.id, "  Третий  "))
            board = assertNotNull(repo.observeBoard(ProjectId("p")).first())
            val comments = board.columns.first().cards.single().comments
            assertEquals(listOf("Первый", "Второй", "Третий"), comments.map { it.text })
            assertTrue(comments.all { it.authorId == "local" })
            assertEquals(setOf("card_id", "author_id", "created_at"), db.boardDao().operationsFor("a").mapNotNull { it.field }.toSet())
            assertTrue(repo.moveCard(card.id, board.columns[1].id, null))
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val restored = assertNotNull(repo.observeBoard(ProjectId("p")).first()).columns[1].cards.single()
            assertEquals(comments.map { it.id }, restored.comments.map { it.id })
            assertEquals("Документы", restored.links.single().title)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { conn -> conn.createStatement().use { it.execute("CREATE TRIGGER fail_comment_operations BEFORE INSERT ON operations WHEN NEW.entity_type = 'card_comment' BEGIN SELECT RAISE(ABORT, 'journal failure'); END") } }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFailsWith<Exception> { repo.addCardComment(card.id, "Откат") }
            assertEquals(3, assertNotNull(repo.observeBoard(ProjectId("p")).first()).columns[1].cards.single().comments.size)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
