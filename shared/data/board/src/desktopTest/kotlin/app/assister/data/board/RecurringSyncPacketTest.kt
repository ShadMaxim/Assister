package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.SyncQueueEntity
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class RecurringSyncPacketTest {
    private val account = "51000000-0000-4000-8000-000000000001"
    private val workspace = "61000000-0000-4000-8000-000000000001"

    private fun repo(db: AssisterDatabase) = RoomBoardRepository(
        db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao(),
    )

    @Test fun packetContainsPersistedSnapshotAndSurvivesReopen() = runTest {
        val dir = Files.createTempDirectory("assister-recurring-packet")
        val path = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = path).setDriver(BundledSQLiteDriver()).build()
        try {
            var db = open()
            var repo = repo(db)
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(column, "Повторять")
            val template = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
            assertTrue(repo.setCardDescription(template, "Важное описание"))
            assertTrue(repo.setCardDeadlineWithTime(template, LocalDate(2026, 12, 4), LocalTime(14, 32, 5, 123456789)))
            assertTrue(repo.addChecklistItem(template, "Первый"))
            assertTrue(repo.addChecklistItem(template, "Второй"))
            val templateItems = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().checklist
            assertTrue(repo.setChecklistItemDone(templateItems.first().id, true))
            assertTrue(repo.setCardWeeklyRecurrence(template, true))
            assertFailsWith<IllegalArgumentException> { repo.materializeRecurringCardsWithSyncPackets(LocalDate(2026, 11, 24), account, workspace) }
            assertFailsWith<IllegalArgumentException> { repo.materializeRecurringCardsWithSyncPackets(LocalDate(2026, 11, 23), "invalid", workspace) }
            assertEquals(1, repo.materializeRecurringCardsWithSyncPackets(LocalDate(2026, 11, 23), account, workspace))
            assertEquals(0, repo.materializeRecurringCardsWithSyncPackets(LocalDate(2026, 11, 23), account, workspace))
            val cards = db.boardDao().observeCards(project.value).first()
            val instance = cards.single { it.id != template.value }
            val items = db.checklistDao().observeItems(instance.id).first()
            val packet = db.syncQueueDao().forWorkspace(account, workspace).single()
            assertEquals("pending", packet.state)
            val body = Json.parseToJsonElement(packet.payload).jsonObject
            val params = body.getValue("params").jsonObject
            assertEquals("y01_create_recurring_instance", body.getValue("rpc").jsonPrimitive.content)
            assertEquals(account, packet.accountId)
            assertEquals(workspace, params.getValue("p_workspace").jsonPrimitive.content)
            assertEquals(packet.operationId, params.getValue("p_operation").jsonPrimitive.content)
            assertEquals(template.value, params.getValue("p_template").jsonPrimitive.content)
            assertEquals("2026-11-23", params.getValue("p_week").jsonPrimitive.content)
            val snapshot = params.getValue("p_snapshot").jsonObject
            assertEquals(instance.id, snapshot.getValue("id").jsonPrimitive.content)
            assertEquals(instance.columnId, snapshot.getValue("column_id").jsonPrimitive.content)
            assertEquals(instance.title, snapshot.getValue("title").jsonPrimitive.content)
            assertEquals(instance.description, snapshot.getValue("description").jsonPrimitive.content)
            assertEquals(instance.sortKey, snapshot.getValue("sort_key").jsonPrimitive.content)
            assertEquals(instance.deadline, snapshot.getValue("deadline").jsonPrimitive.content)
            assertEquals(instance.deadlineTime, snapshot.getValue("deadline_time").jsonPrimitive.content)
            assertEquals(instance.source, snapshot.getValue("source").jsonPrimitive.content)
            assertEquals(instance.createdAt.toString(), snapshot.getValue("created_at").jsonPrimitive.content)
            val sentItems = params.getValue("p_items").jsonArray.map { it.jsonObject }
            assertEquals(items.map { it.id }, sentItems.map { it.getValue("id").jsonPrimitive.content })
            assertEquals(items.map { it.title }, sentItems.map { it.getValue("title").jsonPrimitive.content })
            assertEquals(items.map { it.sortKey }, sentItems.map { it.getValue("sort_key").jsonPrimitive.content })
            assertTrue(items.none { it.isDone })
            assertTrue(items.none { item -> templateItems.any { it.id.value == item.id } })
            assertTrue(db.syncQueueDao().forWorkspace("other", workspace).isEmpty())
            db.close()
            db = open(); repo = repo(db)
            assertEquals(packet, db.syncQueueDao().forWorkspace(account, workspace).single())
            assertEquals(0, repo.materializeRecurringCardsWithSyncPackets(LocalDate(2026, 11, 23), account, workspace))
            assertEquals(1, repo.materializeRecurringCardsWithSyncPackets(LocalDate(2026, 11, 30), account, workspace))
            val packets = db.syncQueueDao().forWorkspace(account, workspace)
            assertEquals(2, packets.size)
            assertNotEquals(packets[0].operationId, packets[1].operationId)
            assertNotEquals(packets[0].payload, packets[1].payload)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun onePacketFailureRollsBackEveryInstanceAndHistory() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = repo(db)
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(column, "Один"); repo.addCard(column, "Два")
            val original = db.boardDao().observeCards(project.value).first()
            for (card in original) {
                val id = app.assister.domain.api.model.CardId(card.id)
                assertTrue(repo.addChecklistItem(id, "Шаблон"))
                assertTrue(repo.setCardWeeklyRecurrence(id, true))
            }
            val history = original.associate { it.id to db.boardDao().operationsFor(it.id) }
            val collision = SyncQueueEntity(operationId = "collision", accountId = account, workspaceId = workspace,
                protocolVersion = 1, payload = "existing", state = "pending", createdAt = 1)
            db.syncQueueDao().enqueue(collision)
            val attemptedIds = mutableListOf<String>()
            assertFailsWith<Exception> {
                db.boardDao().materializeRecurringCards("2026-11-23", 42) { card, _ ->
                    attemptedIds.add(card.id)
                    collision.copy(operationId = if (attemptedIds.size == 1) "temporary" else "collision")
                }
            }
            assertEquals(2, attemptedIds.size)
            assertEquals(original.map { it.id }, db.boardDao().observeCards(project.value).first().map { it.id })
            attemptedIds.forEach { id ->
                assertTrue(db.boardDao().operationsFor(id).isEmpty())
                assertTrue(db.checklistDao().observeItems(id).first().isEmpty())
            }
            original.forEach { assertEquals(history.getValue(it.id), db.boardDao().operationsFor(it.id)) }
            assertEquals(listOf("existing"), db.syncQueueDao().forWorkspace(account, workspace).map { it.payload })
            assertEquals(2, repo.materializeRecurringCardsWithSyncPackets(LocalDate(2026, 11, 23), account, workspace))
            assertEquals(3, db.syncQueueDao().forWorkspace(account, workspace).size)
        } finally { db.close() }
    }

    @Test fun absentDeadlineIsExplicitlyEncodedAsNull() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = repo(db)
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(column, "Без даты")
            val id = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
            assertTrue(repo.setCardWeeklyRecurrence(id, true))
            assertEquals(1, repo.materializeRecurringCardsWithSyncPackets(LocalDate(2026, 11, 23), account, workspace))
            val params = Json.parseToJsonElement(db.syncQueueDao().forWorkspace(account, workspace).single().payload).jsonObject.getValue("params").jsonObject
            val snapshot = params.getValue("p_snapshot").jsonObject
            assertEquals(JsonNull, snapshot.getValue("deadline"))
            assertEquals(JsonNull, snapshot.getValue("deadline_time"))
            assertTrue(params.getValue("p_items").jsonArray.isEmpty())
        } finally { db.close() }
    }
}
