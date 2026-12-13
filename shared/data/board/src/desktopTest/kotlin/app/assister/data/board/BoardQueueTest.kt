package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.core.time.AccountTimeZoneSettings
import app.assister.domain.api.model.*
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.*

class BoardQueueTest {
    private val account = "51000000-0000-4000-8000-000000000001"
    private val workspace = "61000000-0000-4000-8000-000000000001"
    private val cloud = DatabaseProfile.Cloud(account, workspace)

    private fun AssisterDatabase.repo(profile: DatabaseProfile = cloud) = RoomBoardRepository(
        boardDao(), FixedClock(), checklistDao(), labelDao(), cardLinkDao(), commentDao(), profile,
    )

    private suspend fun AssisterDatabase.packets() = syncQueueDao().forWorkspace(account, workspace).onEach { OperationUpload(it) }
    private fun SyncQueueEntity.body() = Json.parseToJsonElement(payload).jsonObject
    private fun SyncQueueEntity.params() = body().getValue("params").jsonObject
    private fun SyncQueueEntity.rpc() = body().getValue("rpc").jsonPrimitive.content.removePrefix("y01_")

    @Test fun undoToInboxIsPreservedWithoutSubmittingAnInvalidMove() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = db.repo(DatabaseProfile.Cloud(account))
            val project = repo.createProject("Проект")
            val column = repo.observeBoard(project).first()!!.columns.first().id
            val card = repo.addInboxCard("Текст", CardSource.Manual)!!
            val move = repo.moveInboxCard(card, project, column, InboxDeadlineChange.Keep)!!
            repo.undoAction(move)
            assertTrue(db.syncQueueDao().forWorkspace(account, "unresolved").isEmpty())
            db.repo().initAccountTimeZone(AccountTimeZoneSettings(TimeZone.UTC))
            val last = db.packets().last()
            assertEquals("rejected", last.state)
            assertEquals("unsupported_inbox_return", last.failureCode)
            assertEquals(0, db.syncQueueDao().retryRejected(account, workspace, last.operationId))
            assertNull(db.boardDao().cardById(card.value)!!.columnId)
        } finally { db.close() }
    }

    @Test fun projectMutationsIncludeExplicitRestore() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = db.repo()
            val project = repo.createProject("Проект")
            repo.setProjectPinned(project, true)
            repo.setProjectColor(project, ProjectColor.Blue)
            repo.archiveProject(project)
            repo.restoreProject(project)
            repo.archiveProject(project)
            repo.deleteArchivedProject(project)
            val packets = db.packets()
            assertEquals(listOf("create_project", "set_project_field", "set_project_field", "set_project_archive",
                "set_project_archive", "set_project_archive", "delete_project"), packets.map { it.rpc() })
            assertEquals(JsonPrimitive(true), packets[1].params()["p_value"])
            assertEquals(JsonNull, packets[4].params()["p_archived_at"])
        } finally { db.close() }
    }

    @Test fun actionsAreAtomicAndOrderedEvenAtTheSameTime() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = db.repo()
            val project = repo.createProject("Проект")
            val column = repo.observeBoard(project).first()!!.columns.first().id
            val card = repo.addVoiceCard(column, "Текст")!!
            assertTrue(repo.setCardTitle(card, "Новое"))
            assertTrue(repo.setCardDescription(card, "Описание"))
            assertTrue(repo.setCardDeadlineWithTime(card, LocalDate(2026, 12, 14), LocalTime(14, 30)))
            assertNotNull(repo.setCardDoneWithUndo(card, true))
            assertNotNull(repo.setCardDoneWithUndo(card, true))
            repo.undoAction(repo.observeLatestUndo().first()!!.id)
            assertTrue(repo.deleteCard(card))
            repo.undoAction(repo.observeLatestUndo().first()!!.id)
            val packets = db.packets()
            assertEquals(listOf("create_project", "create_card", "set_card_text", "set_card_text",
                "set_card_deadline", "set_card_status", "set_card_status", "delete_card", "restore_deleted_card"),
                packets.map { it.rpc() })
            assertEquals(3, packets.first().params().getValue("p_columns").jsonArray.size)
            assertEquals(JsonPrimitive("voice"), packets[1].params()["p_source"])
            assertEquals(JsonPrimitive("14:30"), packets[4].params()["p_time"])
            assertEquals(JsonPrimitive(false), packets[6].params()["p_done"])
            assertEquals(JsonPrimitive(packets[7].operationId), packets.last().params()["p_delete_operation"])
            assertEquals(packets.size, packets.map { it.operationId }.distinct().size)
            packets.forEach {
                assertEquals(JsonPrimitive(workspace), it.params()["p_workspace"])
                assertEquals(JsonPrimitive(it.operationId), it.params()["p_operation"])
            }
            val history = db.boardDao().operationsFor(card.value)
            assertEquals(1, db.syncQueueDao().markAccepted(account, workspace, packets[1].operationId))
            assertEquals(1, db.syncQueueDao().markRejected(account, workspace, packets[2].operationId, "conflict"))
            assertEquals(history, db.boardDao().operationsFor(card.value))
        } finally { db.close() }
    }

    @Test fun nestedAndCompoundActionsUseTheirActualSnapshots() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = db.repo()
            val project = repo.createProject("Проект")
            val column = repo.observeBoard(project).first()!!.columns.first().id
            val card = repo.addInboxCard("Текст", CardSource.Manual)!!
            repo.moveInboxCard(card, project, column, InboxDeadlineChange.Set(null))
            assertEquals(JsonPrimitive(true), db.packets().last().params()["p_change_deadline"])
            assertTrue(repo.addCardComment(card, "Ответ"))
            assertTrue(repo.addChecklistItem(card, "Пункт"))
            val item = ChecklistItemId(db.checklistDao().observeItems(card.value).first().single().id)
            repo.setChecklistItemDone(item, true)
            repo.renameChecklistItem(item, "Правка")
            repo.addCardLink(card, "Сайт", "https://example.com")
            val link = CardLinkId(db.cardLinkDao().observeProjectLinks(project.value).first().single().id)
            repo.editCardLink(link, "Ссылка", "https://example.com")
            repo.deleteCardLink(link)
            repo.createAndAssignLabel(card, "Сегодня")
            val label = LabelId(db.labelDao().observeLabels().first().single().id)
            repo.setLabelAssigned(card, label, false)
            repo.setLabelAssigned(card, label, true)
            repo.setCardWeeklyRecurrence(card, true)
            assertEquals(1, repo.materializeRecurringCards(LocalDate(2026, 11, 23)))
            repo.addColumn(project, "Дополнительно")
            val custom = repo.observeBoard(project).first()!!.columns.last().id
            repo.renameColumn(custom, "Новая")
            repo.moveCardWithUndo(card, custom, null, false)
            repo.deleteCustomColumn(custom)
            repo.saveAccountTimeZone(AccountTimeZoneSettings(TimeZone.UTC))
            val packets = db.packets()
            assertEquals(listOf("create_project", "create_card", "move_inbox_card", "create_comment",
                "checklist", "checklist", "checklist", "card_link", "card_link", "card_link",
                "create_and_assign_label", "assign_label", "assign_label", "set_card_recurrence",
                "create_recurring_instance", "create_column", "set_column_field", "move_card",
                "delete_column", "set_account_time_zone"), packets.map { it.rpc() })
            assertEquals(1, packets[14].params().getValue("p_items").jsonArray.size)
            assertEquals(1, packets[18].params().getValue("p_moves").jsonArray.size)
        } finally { db.close() }
    }

    @Test fun failedBindingRollsBackEveryPacketAndCanBeRetried() = runTest {
        val db = inMemoryDatabase()
        try {
            val offline = db.repo(DatabaseProfile.Cloud(account))
            offline.createProject("Раз")
            offline.createProject("Два")
            val dao = db.boardDao()
            val staged = dao.unboundPackets(account)
            assertEquals(2, staged.size)
            assertFailsWith<IllegalStateException> {
                dao.writeWithQueue {
                    db.repo().initAccountTimeZone(AccountTimeZoneSettings(TimeZone.UTC))
                    assertEquals(2, db.packets().size)
                    error("Interrupted before commit")
                }
            }
            assertNull(dao.meta("sync.workspace"))
            assertEquals(staged, dao.unboundPackets(account))
            val online = db.repo(cloud.copy(initialTimeZone = "Europe/Minsk"))
            assertEquals("Europe/Minsk", online.initAccountTimeZone(AccountTimeZoneSettings(TimeZone.UTC)).current.id)
            assertEquals(staged.map { it.operationId }, db.packets().map { it.operationId })
            assertTrue(dao.unboundPackets(account).isEmpty())
            offline.createProject("Три")
            assertEquals(3, db.packets().size)
        } finally { db.close() }
    }

    @Test fun bindingAndRollbackSurviveRestart() = runTest {
        val dir = Files.createTempDirectory("assister-y03")
        val file = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = file).setDriver(BundledSQLiteDriver()).build()
        var db = open()
        try {
            val legacy = db.repo(DatabaseProfile.Local).createProject("Старый")
            val history = db.boardDao().operationsFor(legacy.value)
            assertTrue(db.packets().isEmpty())
            val repo = db.repo(DatabaseProfile.Cloud(account))
            val card = repo.addInboxCard("До", CardSource.Manual)!!
            val staged = db.boardDao().unboundPackets(account).single()
            assertTrue(db.packets().isEmpty())
            db.close()
            db = open()
            db.repo().initAccountTimeZone(AccountTimeZoneSettings(TimeZone.UTC))
            val packet = db.packets().single()
            assertEquals(staged.sequence, packet.sequence)
            assertEquals(staged.operationId, packet.operationId)
            assertEquals(JsonPrimitive(workspace), packet.params()["p_workspace"])
            assertEquals(history, db.boardDao().operationsFor(legacy.value))
            assertFailsWith<IllegalStateException> { db.repo(DatabaseProfile.Cloud(workspace, account)).createProject("Чужой") }
            assertFailsWith<IllegalStateException> { db.repo(DatabaseProfile.Cloud(account, account)).createProject("Чужой") }
            val before = db.boardDao().operationsFor(card.value)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.createStatement().use {
                    it.execute("CREATE TRIGGER fail_queue BEFORE INSERT ON sync_queue BEGIN SELECT RAISE(ABORT, 'queue failure'); END")
                }
            }
            db = open()
            assertFails { db.repo().setInboxCardDeadline(card, LocalDate(2026, 12, 14)) }
            db.close()
            db = open()
            assertNull(db.boardDao().cardById(card.value)!!.deadline)
            assertEquals(before, db.boardDao().operationsFor(card.value))
            assertEquals(listOf(packet), db.packets())
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }
}
