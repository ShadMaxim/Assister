package app.assister.data.board

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.dao.ProfileExportData
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ClosedWeekEntity
import app.assister.core.database.entity.ClosedWeekProjectEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.MetaEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.core.database.entity.WeekSummaryCardEntity
import app.assister.core.time.AccountTimeZoneSettings
import app.assister.domain.api.model.CardSource
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ProfileExportTest {
    private val exportedAt = Instant.parse("2026-12-02T09:30:00Z")

    private fun parse(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test fun emptyProfileHasEmptyCollections() = runTest {
        val db = inMemoryDatabase()
        try {
            val json = RoomProfileExportRepository(db.profileExportDao()).buildJson(exportedAt, "1.0.0")
            val root = parse(json)
            assertEquals("1", root.getValue("formatVersion").jsonPrimitive.content)
            for (key in listOf("projects", "inbox", "weeks", "labels")) assertEquals(JsonArray(emptyList()), root.getValue(key), key)
            assertEquals(JsonObject(emptyMap()), root.getValue("settings"))
        } finally { db.close() }
    }

    @Test fun liveDataIsExportedAndDeletedDataIsNot() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            repo.saveAccountTimeZone(AccountTimeZoneSettings(TimeZone.of("Europe/Minsk")))
            val project = repo.createProject("Дом")
            repo.createProject("Пустой")
            val board = assertNotNull(repo.observeBoard(project).first())
            val column = board.columns.first().id
            repo.addCard(column, "Купить молоко")
            repo.addCard(column, "Удалить меня")
            val cards = assertNotNull(repo.observeBoard(project).first()).columns.first().cards
            val milk = cards.first { it.title == "Купить молоко" }.id
            val gone = cards.first { it.title == "Удалить меня" }.id
            repo.addCardComment(milk, "Комментарий")
            repo.addCardLink(milk, "Сайт", "https://example.com")
            repo.addChecklistItem(milk, "Пункт")
            repo.createAndAssignLabel(milk, "Срочно")
            repo.deleteCard(gone)
            repo.addInboxCard("Входящая мысль", CardSource.Manual)

            val text = RoomProfileExportRepository(db.profileExportDao()).buildJson(exportedAt, "1.0.0")
            assertTrue("Купить молоко" in text, "кириллица должна быть записана как есть")
            assertFalse("Удалить меня" in text)
            val root = parse(text)
            assertEquals("Europe/Minsk", root.getValue("accountTimeZone").jsonPrimitive.content)
            assertEquals("2026-12-02T12:30:00+03:00", root.getValue("exportedAt").jsonPrimitive.content)
            val projects = root.getValue("projects").jsonArray
            assertEquals(2, projects.size)
            val home = projects.map { it.jsonObject }.first { it.getValue("name").jsonPrimitive.content == "Дом" }
            val exportedCards = home.getValue("columns").jsonArray.flatMap { it.jsonObject.getValue("cards").jsonArray }.map { it.jsonObject }
            val exported = exportedCards.single()
            assertEquals("Комментарий", exported.getValue("comments").jsonArray.single().jsonObject.getValue("text").jsonPrimitive.content)
            assertEquals("Пункт", exported.getValue("checklist").jsonArray.single().jsonObject.getValue("title").jsonPrimitive.content)
            assertEquals("https://example.com", exported.getValue("links").jsonArray.single().jsonObject.getValue("url").jsonPrimitive.content)
            assertEquals(1, exported.getValue("labelIds").jsonArray.size)
            assertEquals("Срочно", root.getValue("labels").jsonArray.single().jsonObject.getValue("name").jsonPrimitive.content)
            assertEquals("Входящая мысль", root.getValue("inbox").jsonArray.single().jsonObject.getValue("title").jsonPrimitive.content)
            // Повторная выгрузка не меняет данные и даёт тот же результат.
            assertEquals(text, RoomProfileExportRepository(db.profileExportDao()).buildJson(exportedAt, "1.0.0"))
        } finally { db.close() }
    }

    @Test fun matchesReferenceSnapshot() {
        val data = ProfileExportData(
            projects = listOf(ProjectEntity("p1", "Работа", "a", true, "blue", 0, 0, null, null)),
            columns = listOf(ColumnEntity("c1", "p1", "Текущая неделя", "current_week", "a", 0, 0, null)),
            cards = listOf(
                CardEntity("k1", "c1", "Отчёт", "", "a", true, 1000, "2026-12-05", 2, "2026-11-23", 0, 0, null),
            ),
            checklistItems = emptyList(), labels = emptyList(), cardLabels = emptyList(), links = emptyList(), comments = emptyList(),
            weeks = listOf(ClosedWeekEntity("2026-11-23", 5000, 1, 0, 0)),
            weekProjects = listOf(ClosedWeekProjectEntity("2026-11-23", "p1", 1, 0, 0)),
            weekCards = listOf(WeekSummaryCardEntity("2026-11-23", "k1", "Отчёт", "Работа", 2, 0)),
            meta = listOf(MetaEntity("account_time_zone", "UTC"), MetaEntity("settings.board.hide_completed", "true")),
        )
        val expected = Json.parseToJsonElement(
            """
            {"formatVersion":1,"exportedAt":"2026-12-02T09:30:00Z","appVersion":"1.0.0","accountTimeZone":"UTC",
             "settings":{"board.hide_completed":true},"labels":[],
             "projects":[{"id":"p1","name":"Работа","color":"blue","isPinned":true,"createdAt":"1970-01-01T00:00:00Z","updatedAt":"1970-01-01T00:00:00Z","archivedAt":null,
               "columns":[{"id":"c1","title":"Текущая неделя","kind":"current_week","createdAt":"1970-01-01T00:00:00Z","updatedAt":"1970-01-01T00:00:00Z",
                 "cards":[{"id":"k1","title":"Отчёт","description":"","isDone":true,"doneAt":"1970-01-01T00:00:01Z","deadline":"2026-12-05","carryCount":2,
                   "archivedWeekStart":"2026-11-23","source":"manual","createdAt":"1970-01-01T00:00:00Z","updatedAt":"1970-01-01T00:00:00Z",
                   "labelIds":[],"checklist":[],"links":[],"comments":[]}]}]}],
             "inbox":[],
             "weeks":[{"weekStart":"2026-11-23","closedAt":"1970-01-01T00:00:05Z","archivedCount":1,"carriedCount":0,"raisedCount":0,"inboxArchived":0,"mostCarried":[],
               "projects":[{"projectId":"p1","archived":1,"carried":0,"raised":0}],
               "cards":[{"cardId":"k1","title":"Отчёт","projectName":"Работа","carryCount":2,"position":0}]}]}
            """,
        )
        assertEquals(expected, Json.parseToJsonElement(buildProfileJson(data, exportedAt, "1.0.0")))
    }

    private val dispatchers = object : AppDispatchers {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val mainImmediate: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Test fun writerReplacesFileAtomicallyAndLeavesNoTemporaryFiles() = runTest {
        val dir = Files.createTempDirectory("assister-export")
        try {
            val target = dir.resolve("out.json")
            Files.writeString(target, "старое")
            DesktopProfileFileWriter(dispatchers).write(target.toString(), "новое")
            assertEquals("новое", Files.readString(target))
            assertEquals(listOf("out.json"), Files.list(dir).use { s -> s.map { it.fileName.toString() }.toList() })
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun writerFailureLeavesNoPartialResult() = runTest {
        val dir = Files.createTempDirectory("assister-export")
        try {
            // Каталога нет: запись невозможна, ничего не создаётся.
            assertFails { DesktopProfileFileWriter(dispatchers).write(dir.resolve("missing/out.json").toString(), "x") }
            // Цель — непустой каталог: замена невозможна, цель и временные файлы не страдают.
            val blocker = dir.resolve("blocked").also { Files.createDirectory(it); Files.writeString(it.resolve("keep"), "1") }
            assertFails { DesktopProfileFileWriter(dispatchers).write(blocker.toString(), "x") }
            assertEquals("1", Files.readString(blocker.resolve("keep")))
            assertEquals(listOf("blocked"), Files.list(dir).use { s -> s.map { it.fileName.toString() }.toList() })
        } finally { dir.toFile().deleteRecursively() }
    }
}
