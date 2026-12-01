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

class LabelMigrationTest {
    @Test fun migratesAndSharesLabelsAcrossProjectsWithoutRemovingOthers() = runTest {
        val dir = Files.createTempDirectory("assister-label-migration")
        val file = dir.resolve("room.db")
        try {
            val schema = Json.parseToJsonElement(Files.readString(Path.of(System.getProperty("assister.schemaV4")))).jsonObject.getValue("database").jsonObject
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection -> connection.createStatement().use { sql ->
                for (entity in schema.getValue("entities").jsonArray) {
                    val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                    fun run(template: String) { sql.execute(template.replace("\${TABLE_NAME}", table)) }
                    run(entity.jsonObject.getValue("createSql").jsonPrimitive.content)
                    entity.jsonObject["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
                }
                schema.getValue("setupQueries").jsonArray.forEach { sql.execute(it.jsonPrimitive.content) }
                sql.execute("PRAGMA user_version = 4")
                sql.execute("INSERT INTO projects (id,name,sort_key,is_pinned,color,created_at,updated_at,deleted_at,archived_at) VALUES ('p1','Первый','a',0,'green',1,1,NULL,NULL),('p2','Второй','b',0,'green',1,1,NULL,NULL)")
                sql.execute("INSERT INTO board_columns VALUES ('x1','p1','Текущая','current_week','a',1,1,NULL),('x2','p2','Текущая','current_week','a',1,1,NULL)")
                sql.execute("INSERT INTO cards VALUES ('c1','x1','Первая','текст','a',0,NULL,NULL,0,NULL,1,1,NULL),('c2','x2','Вторая','','a',0,NULL,NULL,0,NULL,1,1,NULL)")
                sql.execute("INSERT INTO checklist_items VALUES ('item','c1','Сохранить','a',1,1,1,NULL)")
            } }
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString()).addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13).setDriver(BundledSQLiteDriver()).build()
            var db = open()
            var repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertEquals("Сохранить", assertNotNull(repo.observeBoard(ProjectId("p1")).first()).columns.single().cards.single().checklist.single().title)
            val a = assertNotNull(repo.observeBoard(ProjectId("p1")).first()).columns.single().cards.single().id
            val b = assertNotNull(repo.observeBoard(ProjectId("p2")).first()).columns.single().cards.single().id
            assertTrue(repo.createAndAssignLabel(a, "  Поиск  "))
            assertTrue(repo.createAndAssignLabel(b, "ПОИСК"))
            var boardA = assertNotNull(repo.observeBoard(ProjectId("p1")).first())
            var boardB = assertNotNull(repo.observeBoard(ProjectId("p2")).first())
            assertEquals(listOf("Поиск"), boardA.labels.map { it.name }); assertEquals(1, boardB.labels.size)
            val label = boardA.labels.single().id
            assertEquals(listOf(label), boardA.columns.single().cards.single().labelIds)
            assertEquals(listOf(label), boardB.columns.single().cards.single().labelIds)
            assertTrue(repo.setLabelAssigned(a, label, false))
            boardA = assertNotNull(repo.observeBoard(ProjectId("p1")).first())
            boardB = assertNotNull(repo.observeBoard(ProjectId("p2")).first())
            assertTrue(boardA.columns.single().cards.single().labelIds.isEmpty())
            assertEquals(listOf(label), boardB.columns.single().cards.single().labelIds)
            assertEquals(listOf(label), boardA.labels.map { it.id })
            assertTrue(repo.setLabelAssigned(a, label, true))
            assertFalse(repo.createAndAssignLabel(a, "  "))
            db.close(); db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertEquals(listOf(label), assertNotNull(repo.observeBoard(ProjectId("p1")).first()).columns.single().cards.single().labelIds)
            assertEquals(listOf(label), assertNotNull(repo.observeBoard(ProjectId("p2")).first()).columns.single().cards.single().labelIds)
            assertEquals(2, db.boardDao().operationsFor(label.value).size)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { conn -> conn.createStatement().use { it.execute("CREATE TRIGGER fail_label_operations BEFORE INSERT ON operations WHEN NEW.entity_type = 'card_label' BEGIN SELECT RAISE(ABORT, 'journal failure'); END") } }
            db = open(); repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            assertFailsWith<Exception> { repo.createAndAssignLabel(a, "Откат") }
            assertEquals(listOf("Поиск"), assertNotNull(repo.observeBoard(ProjectId("p1")).first()).labels.map { it.name })
            assertFailsWith<Exception> { repo.setLabelAssigned(a, label, false) }
            assertEquals(listOf(label), assertNotNull(repo.observeBoard(ProjectId("p1")).first()).columns.single().cards.single().labelIds)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }
}
