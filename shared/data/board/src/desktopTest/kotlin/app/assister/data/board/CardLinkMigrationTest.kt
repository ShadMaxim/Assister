package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.*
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

class CardLinkMigrationTest {
    @Test fun migrateAndPreserveOrderedLinksAfterMoveAndRestart() = runTest {
        val dir = Files.createTempDirectory("assister-links")
        val file = dir.resolve("db")
        try {
            val schema = Json.parseToJsonElement(Files.readString(Path.of(System.getProperty("assister.schemaV5")))).jsonObject.getValue("database").jsonObject
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection -> connection.createStatement().use { sql ->
                for (entity in schema.getValue("entities").jsonArray) {
                    val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                    fun run(template: String) { sql.execute(template.replace("\${TABLE_NAME}", table)) }
                    run(entity.jsonObject.getValue("createSql").jsonPrimitive.content)
                    entity.jsonObject["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
                }
                schema.getValue("setupQueries").jsonArray.forEach { sql.execute(it.jsonPrimitive.content) }
                sql.execute("PRAGMA user_version = 5")
                sql.execute("INSERT INTO projects (id,name,sort_key,is_pinned,color,created_at,updated_at,deleted_at,archived_at) VALUES ('p','Проект','a',0,'green',1,1,NULL,NULL)")
                sql.execute("INSERT INTO board_columns VALUES ('a','p','Текущая','current_week','a',1,1,NULL),('b','p','Следующая','next_week','b',1,1,NULL)")
                sql.execute("INSERT INTO cards VALUES ('c','a','Карточка','Описание','a',0,NULL,NULL,0,NULL,1,1,NULL)")
                sql.execute("INSERT INTO checklist_items VALUES ('item','c','Пункт','a',1,1,1,NULL)")
                sql.execute("INSERT INTO labels VALUES ('tag','метка','метка',1,1,NULL)")
                sql.execute("INSERT INTO card_labels VALUES ('assoc','c','tag',1,1,NULL)")
            } }
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            var board = assertNotNull(repo.observeBoard(ProjectId("p")).first())
            val card = board.columns.first().cards.single()
            assertEquals("Пункт", card.checklist.single().title); assertEquals(1, card.labelIds.size)
            assertFalse(repo.addCardLink(card.id, "Ссылка", "javascript:alert(1)"))
            assertFalse(repo.addCardLink(card.id, " ", "https://example.com"))
            assertTrue(repo.addCardLink(card.id, "Документы", "https://example.com/docs"))
            assertTrue(repo.addCardLink(card.id, "Макет", "http://example.org/"))
            board = assertNotNull(repo.observeBoard(ProjectId("p")).first())
            val links = board.columns.first().cards.single().links
            assertEquals(listOf("Документы", "Макет"), links.map { it.title })
            assertTrue(repo.editCardLink(links[0].id, "Новые документы", "https://example.com/new"))
            assertTrue(repo.moveCard(card.id, board.columns[1].id, null))
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            board = assertNotNull(repo.observeBoard(ProjectId("p")).first())
            val restored = board.columns[1].cards.single()
            assertEquals(listOf(links[0].id, links[1].id), restored.links.map { it.id })
            assertEquals(listOf("Новые документы", "Макет"), restored.links.map { it.title })
            assertEquals("https://example.com/new", restored.links[0].url)
            assertEquals("Пункт", restored.checklist.single().title); assertEquals(1, restored.labelIds.size)
            assertTrue(repo.deleteCardLink(links[0].id)); assertEquals(listOf(links[1].id), assertNotNull(repo.observeBoard(ProjectId("p")).first()).columns[1].cards.single().links.map { it.id })
            assertFalse(repo.editCardLink(links[0].id, "Старая", "https://example.com"))
            assertTrue(db.boardDao().operationsFor(links[0].id.value).any { it.action == "delete" })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { conn -> conn.createStatement().use { it.execute("CREATE TRIGGER fail_link_operations BEFORE INSERT ON operations WHEN NEW.entity_type = 'card_link' BEGIN SELECT RAISE(ABORT, 'journal failure'); END") } }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFailsWith<Exception> { repo.editCardLink(links[1].id, "Откат", "https://example.net") }
            assertEquals("Макет", assertNotNull(repo.observeBoard(ProjectId("p")).first()).columns[1].cards.single().links.single().title)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
