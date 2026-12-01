@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.Migration1To2
import app.assister.core.database.Migration2To3
import app.assister.core.database.Migration3To4
import app.assister.core.database.Migration4To5
import app.assister.core.database.Migration5To6
import app.assister.core.database.Migration6To7
import app.assister.core.database.Migration7To8
import app.assister.core.database.Migration8To9
import app.assister.core.database.Migration9To10
import app.assister.core.database.Migration10To11
import app.assister.core.database.Migration11To12
import app.assister.core.database.Migration12To13
import app.assister.core.database.entity.ChecklistItemEntity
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
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ChecklistMigrationTest {
    @Test fun migratesVersionThreeAndPersistsIndependentItemsAndJournal() = runTest {
        val dir = Files.createTempDirectory("assister-checklist-migration")
        val file = dir.resolve("room.db")
        try {
            val schema = Json.parseToJsonElement(Files.readString(Path.of(System.getProperty("assister.schemaV3"))))
                .jsonObject.getValue("database").jsonObject
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    for (entity in schema.getValue("entities").jsonArray) {
                        val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                        fun run(template: String) { sql.execute(template.replace("\${TABLE_NAME}", table)) }
                        run(entity.jsonObject.getValue("createSql").jsonPrimitive.content)
                        entity.jsonObject["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
                    }
                    schema.getValue("setupQueries").jsonArray.forEach { sql.execute(it.jsonPrimitive.content) }
                    sql.execute("PRAGMA user_version = 3")
                    sql.execute("INSERT INTO projects (id,name,sort_key,is_pinned,color,created_at,updated_at,deleted_at,archived_at) VALUES ('p','Проект','a',0,'green',1,1,NULL,NULL)")
                    sql.execute("INSERT INTO board_columns VALUES ('col','p','Текущая','current_week','a',1,1,NULL)")
                    sql.execute("INSERT INTO cards VALUES ('card','col','Задача','Описание','a',1,1,'2026-12-01',2,NULL,1,1,NULL)")
                    sql.execute("INSERT INTO operations VALUES ('history','card','card','create',NULL,'Задача',1,NULL)")
                }
            }
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString())
                .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            var dao = db.checklistDao()
            val board = assertNotNull(repo.observeBoard(ProjectId("p")).first())
            assertEquals("Задача", board.columns.single().cards.single().title)
            assertEquals("Описание", board.columns.single().cards.single().description)
            assertTrue(board.columns.single().cards.single().isDone)
            assertEquals("history", db.boardDao().operationsFor("card").single().id)
            assertTrue(dao.observeItems("card").first().isEmpty())
            val first = ChecklistItemEntity(Uuid.random().toString(), "card", "Первый", "a", false, 10, 10, null)
            val second = ChecklistItemEntity(Uuid.random().toString(), "card", "Второй", "b", false, 11, 11, null)
            assertTrue(dao.createItem(first)); assertTrue(dao.createItem(second))
            assertFalse(dao.createItem(first.copy(id = Uuid.random().toString(), cardId = "missing")))
            assertTrue(dao.setDone(first.id, true, 12)); assertTrue(dao.setDone(first.id, true, 13))
            assertTrue(dao.setTitle(second.id, "Изменён", 14)); assertTrue(dao.setSortKey(second.id, "0", 15))
            assertEquals(listOf(second.id, first.id), dao.observeItems("card").first().map { it.id })
            assertEquals(listOf(false, true), dao.observeItems("card").first().map { it.isDone })
            val ops = db.boardDao().operationsFor(first.id)
            assertEquals(4, ops.count { it.action == "set" })
            assertEquals(1, ops.count { it.field == "is_done" && it.value == "true" })
            assertEquals("card", ops.single { it.field == "card_id" }.value)
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao()); dao = db.checklistDao()
            val restored = dao.observeItems("card").first()
            assertEquals(listOf(second.id, first.id), restored.map { it.id })
            assertEquals(listOf(false, true), restored.map { it.isDone })
            assertEquals("Изменён", restored.first().title)
            assertEquals("Описание", assertNotNull(repo.observeBoard(ProjectId("p")).first()).columns.single().cards.single().description)
            assertTrue(dao.deleteItem(first.id, 16))
            assertFalse(dao.setDone(first.id, false, 17))
            assertFalse(dao.deleteItem(first.id, 18))
            assertEquals(listOf(second.id), dao.observeItems("card").first().map { it.id })
            assertEquals(1, db.boardDao().operationsFor(first.id).count { it.action == "delete" })
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { conn -> conn.createStatement().use { sql ->
                sql.executeQuery("SELECT deleted_at FROM checklist_items WHERE id = '${first.id}'").use { rs -> assertTrue(rs.next()); assertEquals(16, rs.getLong(1)) }
                sql.execute("CREATE TRIGGER fail_checklist_operations BEFORE INSERT ON operations WHEN NEW.entity_type = 'checklist_item' BEGIN SELECT RAISE(ABORT, 'journal failure'); END")
            } }
            db = open(); dao = db.checklistDao()
            assertFailsWith<Exception> { dao.setDone(second.id, true, 19) }
            assertFalse(dao.observeItems("card").first().single().isDone)
            val rejected = ChecklistItemEntity(Uuid.random().toString(), "card", "Откат", "c", false, 20, 20, null)
            assertFailsWith<Exception> { dao.createItem(rejected) }
            assertEquals(listOf(second.id), dao.observeItems("card").first().map { it.id })
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
