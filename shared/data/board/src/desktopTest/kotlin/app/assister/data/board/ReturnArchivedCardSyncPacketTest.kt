package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.AssisterMigrations
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.model.week.ReturnArchivedCardResult
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ReturnArchivedCardSyncPacketTest {
    private val account = "51000000-0000-4000-8000-000000000001"
    private val workspace = "61000000-0000-4000-8000-000000000001"
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }
    private fun repo(db: AssisterDatabase, clock: Clock) = RoomBoardRepository(
        db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao(),
    )

    @Test fun boardAndInboxReturnsCommitPacketsAndSurviveReopen() = runTest {
        val dir = Files.createTempDirectory("assister-return-packet")
        val path = dir.resolve("db").toString()
        fun open() = Room.databaseBuilder<AssisterDatabase>(name = path)
            .addMigrations(*AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
        try {
            var db = open()
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            var repo = repo(db, clock)
            val project = repo.createProject("Проект")
            val current = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(current, "Карточка")
            val card = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
            assertTrue(repo.setCardDescription(card, "Сохранить"))
            assertTrue(repo.addChecklistItem(card, "Пункт"))
            assertTrue(repo.setCardDone(card, true))
            val inbox = assertNotNull(repo.addInboxCard("Входящая", CardSource.Voice))
            assertTrue(repo.setCardDone(inbox, true))
            val week = LocalDate(2026, 11, 23)
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            assertIs<CloseWeekResult.Closed>(DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(week))
            val before = db.boardDao().operationsFor(card.value)
            val collision = SyncQueueEntity(operationId = "collision", accountId = account, workspaceId = workspace,
                protocolVersion = 1, payload = "existing", state = "pending", createdAt = 1)
            db.syncQueueDao().enqueue(collision)
            assertFailsWith<Exception> {
                db.boardDao().returnArchivedCard(card.value, 42, SortKeys::after) { _, _, _ -> collision }
            }
            assertEquals(before, db.boardDao().operationsFor(card.value))
            assertEquals(listOf(card), repo.observeArchivedWeekCards(project, week).first().map { it.id })
            assertEquals(listOf("existing"), db.syncQueueDao().forWorkspace(account, workspace).map { it.payload })
            assertFailsWith<IllegalArgumentException> { repo.returnArchivedCardWithSyncPacket(card, "invalid", workspace) }
            assertEquals(ReturnArchivedCardResult.Returned, repo.returnArchivedCardWithSyncPacket(card, account, workspace))
            assertEquals(ReturnArchivedCardResult.AlreadyReturned, repo.returnArchivedCardWithSyncPacket(card, account, workspace))
            assertEquals(ReturnArchivedCardResult.Returned, repo.returnArchivedCardWithSyncPacket(inbox, account, workspace))
            assertEquals(ReturnArchivedCardResult.AlreadyReturned, repo.returnArchivedCardWithSyncPacket(inbox, account, workspace))
            val packets = db.syncQueueDao().forWorkspace(account, workspace).drop(1)
            assertEquals(2, packets.size)
            val boardParams = Json.parseToJsonElement(packets[0].payload).jsonObject
            assertEquals("y01_return_archived_card", boardParams.getValue("rpc").jsonPrimitive.content)
            val board = boardParams.getValue("params").jsonObject
            assertEquals(workspace, board.getValue("p_workspace").jsonPrimitive.content)
            assertEquals(packets[0].operationId, board.getValue("p_operation").jsonPrimitive.content)
            assertEquals(card.value, board.getValue("p_card").jsonPrimitive.content)
            assertEquals("2026-11-23", board.getValue("p_expected_week").jsonPrimitive.content)
            assertEquals(current.value, board.getValue("p_target").jsonPrimitive.content)
            val savedCard = db.boardDao().observeCards(project.value).first().single { it.id == card.value }
            assertEquals(savedCard.sortKey, board.getValue("p_sort_key").jsonPrimitive.content)
            assertEquals("Сохранить", savedCard.description)
            val inboxParams = Json.parseToJsonElement(packets[1].payload).jsonObject.getValue("params").jsonObject
            assertEquals(inbox.value, inboxParams.getValue("p_card").jsonPrimitive.content)
            assertEquals(JsonNull, inboxParams.getValue("p_target"))
            assertEquals("2026-11-23", inboxParams.getValue("p_expected_week").jsonPrimitive.content)
            assertEquals(1, assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().checklist.size)
            db.close()
            db = open(); repo = repo(db, clock)
            assertEquals(packets, db.syncQueueDao().forWorkspace(account, workspace).drop(1))
            assertEquals(card, assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id)
            assertEquals(inbox, repo.observeInbox().first().single().id)
            db.close()
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun refusedReturnsDoNotCreatePackets() = runTest {
        val db = inMemoryDatabase()
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            val repo = repo(db, clock)
            val project = repo.createProject("Проект")
            val current = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(current, "Карточка")
            val card = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.single().id
            assertTrue(repo.setCardDone(card, true))
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(LocalDate(2026, 11, 23))
            repo.archiveProject(project)
            assertEquals(ReturnArchivedCardResult.ProjectArchived, repo.returnArchivedCardWithSyncPacket(card, account, workspace))
            assertEquals(ReturnArchivedCardResult.Unavailable, repo.returnArchivedCardWithSyncPacket(CardId("missing"), account, workspace))
            assertTrue(db.syncQueueDao().forWorkspace(account, workspace).isEmpty())
        } finally { db.close() }
    }
}
