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
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.model.ProjectId
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ProjectMigrationTest {
    @Test
    fun migratesVersionOneAndPersistsProjectProperties() = runTest {
        val directory = Files.createTempDirectory("assister-migration-test")
        val file = directory.resolve("room.db")
        try {
            val schema = Json.parseToJsonElement(Files.readString(java.nio.file.Path.of(System.getProperty("assister.schemaV1"))))
                .jsonObject.getValue("database").jsonObject
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    for (entity in schema.getValue("entities").jsonArray) {
                        val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                        fun executeTemplate(template: String) {
                            sql.execute(template.replace("\${TABLE_NAME}", table))
                        }
                        executeTemplate(entity.jsonObject.getValue("createSql").jsonPrimitive.content)
                        entity.jsonObject["indices"]?.jsonArray?.forEach { index ->
                            executeTemplate(index.jsonObject.getValue("createSql").jsonPrimitive.content)
                        }
                    }
                    schema.getValue("setupQueries").jsonArray.forEach { sql.execute(it.jsonPrimitive.content) }
                    sql.execute("PRAGMA user_version = 1")
                    sql.execute("INSERT INTO projects VALUES ('p1','Первый','a',0,1,1,NULL), ('p2','Второй','b',1,2,2,NULL), ('p3','Третий','c',0,3,3,NULL)")
                    sql.execute("INSERT INTO board_columns VALUES ('col','p1','Текущая неделя','current_week','a',1,1,NULL)")
                    sql.execute("INSERT INTO cards VALUES ('card','col','Сохранённая карточка','','a',0,NULL,NULL,0,NULL,1,1,NULL)")
                    sql.execute("INSERT INTO operations VALUES ('op','card','card','create',NULL,'Сохранённая карточка',1,NULL)")
                }
            }
            fun open(): AssisterDatabase = Room.databaseBuilder<AssisterDatabase>(name = file.toString())
                .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13).setDriver(BundledSQLiteDriver()).build()

            var database = open()
            var repository = RoomBoardRepository(database.boardDao(), FixedClock(), database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())
            val migrated = repository.observeProjects().first()
            assertEquals(listOf("p2", "p1", "p3"), migrated.map { it.id.value })
            assertEquals(listOf(true, false, false), migrated.map { it.isPinned })
            assertEquals(List(3) { ProjectColor.Green }, migrated.map { it.color })
            assertEquals("Сохранённая карточка", assertNotNull(repository.observeBoard(ProjectId("p1")).first()).columns.single().cards.single().title)
            val oldOperation = database.boardDao().operationsFor("card").single()
            assertEquals("op", oldOperation.id)
            assertFailsWith<Exception> {
                database.boardDao().setProjectColor("p1", "pink", 4, oldOperation)
            }
            assertEquals(ProjectColor.Green, repository.observeProjects().first().single { it.id.value == "p1" }.color)
            repository.setProjectColor(ProjectId("missing"), ProjectColor.Yellow)
            assertEquals(emptyList(), database.boardDao().operationsFor("missing"))

            repository.setProjectPinned(ProjectId("p3"), true)
            repository.setProjectPinned(ProjectId("p3"), true)
            repository.setProjectColor(ProjectId("p3"), ProjectColor.Blue)
            repository.setProjectColor(ProjectId("p3"), ProjectColor.Blue)
            assertEquals(listOf("p2", "p3", "p1"), repository.observeProjects().first().map { it.id.value })
            val projectOperations = database.boardDao().operationsFor("p3")
            assertEquals(mapOf("is_pinned" to "true", "color" to "blue"), projectOperations.associate { requireNotNull(it.field) to requireNotNull(it.value) })
            database.close()

            database = open()
            repository = RoomBoardRepository(database.boardDao(), FixedClock(), database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())
            assertEquals(listOf("p2", "p3", "p1"), repository.observeProjects().first().map { it.id.value })
            assertEquals(ProjectColor.Blue, repository.observeProjects().first().single { it.id.value == "p3" }.color)
            assertEquals(2, database.boardDao().operationsFor("p3").size)
            repository.setProjectPinned(ProjectId("p3"), false)
            assertEquals(listOf("p2", "p1", "p3"), repository.observeProjects().first().map { it.id.value })
            database.close()
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
    @Test
    fun migratesVersionTwoAndPreservesArchivedWeekCardAndHistory() = runTest {
        val directory = Files.createTempDirectory("assister-archive-migration")
        val file = directory.resolve("room.db")
        try {
            val schema = Json.parseToJsonElement(Files.readString(java.nio.file.Path.of(System.getProperty("assister.schemaV2"))))
                .jsonObject.getValue("database").jsonObject
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    for (entity in schema.getValue("entities").jsonArray) {
                        val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                        fun executeTemplate(template: String) { sql.execute(template.replace("\${TABLE_NAME}", table)) }
                        executeTemplate(entity.jsonObject.getValue("createSql").jsonPrimitive.content)
                        entity.jsonObject["indices"]?.jsonArray?.forEach { executeTemplate(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
                    }
                    schema.getValue("setupQueries").jsonArray.forEach { sql.execute(it.jsonPrimitive.content) }
                    sql.execute("PRAGMA user_version = 2")
                    sql.execute("INSERT INTO projects (id,name,sort_key,is_pinned,color,created_at,updated_at,deleted_at) VALUES ('p','Проект','a',1,'blue',1,1,NULL)")
                    sql.execute("INSERT INTO board_columns VALUES ('col','p','Текущая неделя','current_week','a',1,1,NULL)")
                    sql.execute("INSERT INTO cards VALUES ('active','col','Активная','','a',0,NULL,NULL,0,NULL,1,1,NULL)")
                    sql.execute("INSERT INTO cards VALUES ('archived','col','В архиве недели','','b',1,1,NULL,0,'2026-11-16',1,1,NULL)")
                    sql.execute("INSERT INTO operations VALUES ('history','card','archived','create',NULL,'В архиве недели',1,NULL)")
                }
            }
            fun open() = Room.databaseBuilder<AssisterDatabase>(name = file.toString())
                .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13).setDriver(BundledSQLiteDriver()).build()
            var database = open()
            var repository = RoomBoardRepository(database.boardDao(), FixedClock(), database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())
            val id = ProjectId("p")
            assertEquals(id, repository.observeProjects().first().single().id)
            repository.archiveProject(id)
            assertEquals(id, repository.observeArchivedProjects().first().single().id)
            database.close()
            database = open()
            repository = RoomBoardRepository(database.boardDao(), FixedClock(), database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())
            assertEquals(id, repository.observeArchivedProjects().first().single().id)
            repository.restoreProject(id)
            val board = assertNotNull(repository.observeBoard(id).first())
            assertEquals("Активная", board.columns.single().cards.single().title)
            assertEquals(ProjectColor.Blue, board.project.color)
            assertEquals(true, board.project.isPinned)
            assertEquals("history", database.boardDao().operationsFor("archived").single().id)
            database.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use { sql ->
                    sql.executeQuery("SELECT column_id, archived_week_start FROM cards WHERE id = 'archived'").use { result ->
                        kotlin.test.assertTrue(result.next())
                        assertEquals("col", result.getString(1))
                        assertEquals("2026-11-16", result.getString(2))
                    }
                }
            }
        } finally { directory.toFile().deleteRecursively() }
    }

}
