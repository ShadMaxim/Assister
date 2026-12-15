package app.assister.data.board

import app.assister.core.auth.AccountController
import app.assister.core.auth.AccountStatus
import app.assister.domain.api.model.SyncOutcome
import app.assister.domain.api.model.ConflictAction
import app.assister.domain.api.model.ConflictResult
import kotlinx.coroutines.flow.MutableStateFlow

import app.assister.core.auth.AccountSyncAccess
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import app.assister.core.database.buildAssisterDatabase
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ChecklistItemEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.LabelEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.core.database.entity.SyncDownloadRow
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ChecklistItemId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.week.ReturnArchivedCardResult
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class ProfileRevisionDownloadTest {
    @Test
    fun interruptedHistoryResumesAfterRestartWithoutMergingEqualTimestamps() = runTest {
        val dir = Files.createTempDirectory("assister-y08-history")
        val file = dir.resolve("profile.db").toString()
        val server = DownloadTestServer(head = 201)
        val requests = mutableListOf<Long>()
        server.historyPage = { after ->
            requests += after
            if (after == 200L && requests.size == 2) {
                SyncRpcResponse(503, "")
            } else {
                val rows = (after + 1..minOf(after + 200, 201L)).joinToString(",") { n ->
                    """{"id":"$n","delete_operation_id":null,"data":{"id":"$n","card":"one","object":"one",
                    "kind":"card","operation":"51000000-0000-4000-8000-${n.toString().padStart(12, '0')}","at":100,
                    "changes":{"description":["${n - 1}","$n"]}}}"""
                }
                SyncRpcResponse(200, """{"version":1,"workspace_id":"$WorkspaceA","revision":201,"rows":[$rows]}""")
            }
        }
        var db = buildAssisterDatabase(file, Dispatchers.IO)
        try {
            assertEquals(BoardDownloadResult.Failure.RetryLater, db.downloader(server).download())
            assertEquals(200, db.boardDao().operationsFor("one").size)
            db.close()
            db = buildAssisterDatabase(file, Dispatchers.IO)
            repeat(2) { assertEquals(BoardDownloadResult.UpToDate(201), db.downloader(server).download()) }
            assertEquals(listOf(0L, 200L, 200L), requests)
            val history = CardHistory.build(db.boardDao().operationsFor("one"), emptyMap(), mapOf("one" to 0L))
            assertEquals((1..201).map { it.toString() }, history.getValue("one").mapNotNull { it.change?.current })
            assertTrue(db.syncQueueDao().forWorkspace(AccountA, WorkspaceA).isEmpty())
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }


    @Test
    fun lossBetweenPagesAndFailureDuringApplyKeepTheOldCursor() = runTest {
        val dir = Files.createTempDirectory("assister-y04-group")
        val file = dir.resolve("profile.db").toString()
        fun open() = buildAssisterDatabase(file, Dispatchers.IO)
        fun sql(statement: String) = DriverManager.getConnection("jdbc:sqlite:" + file).use { connection ->
            connection.createStatement().use { it.execute(statement) }
        }

        val server = DownloadTestServer()
        val cards = (1..205).map { remoteCard("card-" + it, "custom") }
        server.seedBoard(cards)
        var db = open()
        try {
            assertEquals(BoardDownloadResult.UpToDate(10), db.downloader(server).download())
            val group = cards.mapIndexed { index, card ->
                event(11L + index, index, 206, DownloadEntity.CARD, card.id, json(card.copy(columnId = "later")))
            } + event(216, 205, 206, DownloadEntity.COLUMN, "custom", null)
            server.events = group
            server.head = 216
            server.disconnectAfter = 210

            assertEquals(BoardDownloadResult.Failure.RetryLater, db.downloader(server).download())
            assertEquals("10", db.boardDao().meta(RoomRevisionDownload.CURSOR))
            assertEquals(205, db.syncDownloadDao().cardsInColumn("custom").size)
            db.close()

            server.disconnectAfter = null
            sql(
                "CREATE TRIGGER reject_download BEFORE UPDATE ON board_columns " +
                    "WHEN new.id = 'custom' AND new.deleted_at IS NOT NULL " +
                    "BEGIN SELECT RAISE(ABORT, 'fail after applying card rows'); END",
            )
            db = open()
            assertEquals(BoardDownloadResult.Failure.LocalStorage, db.downloader(server).download())
            assertEquals("10", db.boardDao().meta(RoomRevisionDownload.CURSOR))
            assertEquals(205, db.syncDownloadDao().cardsInColumn("custom").size)
            assertTrue(db.syncDownloadDao().cardsInColumn("later").isEmpty())
            assertNull(db.syncDownloadDao().column("custom")?.deletedAt)
            db.close()

            sql("DROP TRIGGER reject_download")
            db = open()
            val transport = RevisionPageClient(RevisionPageTransport(server::revision))
            val assembler = RevisionGroupAssembler(10)
            val credentials = SyncCredentials(AccountA, "token")
            assertEquals(210L, (transport.read(AccountA, credentials, 10, 200, assembler) as RevisionReadResult.Page).result.readCursor)
            val last = transport.read(AccountA, credentials, 210, 200, assembler) as RevisionReadResult.Page
            RoomRevisionDownload(db, FixedClock()).apply(DownloadProfile(AccountA, WorkspaceA), 10, last.result)
            // Simulate process loss after Room commits and before the assembler is acknowledged.
            assertNotNull(assembler.pendingCommit())
            db.close()

            db = open()
            server.revisionRequests.clear()
            assertEquals(BoardDownloadResult.UpToDate(216), db.downloader(server).download())
            assertEquals(listOf(216L), server.revisionRequests)
            assertEquals(205, db.syncDownloadDao().cardsInColumn("later").size)
            assertNotNull(db.syncDownloadDao().column("custom")?.deletedAt)
            assertTrue(db.boardDao().operationsFor("card-1").isEmpty())
            assertTrue(db.syncQueueDao().forWorkspace(AccountA, WorkspaceA).isEmpty())
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun expiredCursorReplacesServerRowsAndReplaysEditsMadeDuringTheSnapshot() = runTest {
        val dir = Files.createTempDirectory("assister-y04-snapshot")
        val file = dir.resolve("profile.db").toString()
        fun open() = buildAssisterDatabase(file, Dispatchers.IO)
        val server = DownloadTestServer()
        val kept = remoteCard("kept", "custom")
        val removed = remoteCard("removed", "custom")
        val missing = remoteCard("missing", "custom")
        server.seedBoard(listOf(kept, removed, missing))
        var db = open()
        try {
            val legacyProject = db.repo(DatabaseProfile.Local).createProject("Старый проект")
            val localBoard = db.repo(DatabaseProfile.Local)
            localBoard.addCard(localBoard.observeBoard(legacyProject).first()!!.columns.first().id, "Локальная карточка")
            assertEquals(BoardDownloadResult.UpToDate(10), db.downloader(server).download())
            val repo = db.repo()
            assertTrue(repo.setCardDescription(CardId("removed"), "Неотправленный черновик"))
            assertTrue(repo.setCardTitle(CardId("kept"), "Первый текст"))
            assertTrue(repo.setCardTitle(CardId("kept"), "Последний текст"))
            assertNotNull(repo.addInboxCard("Локальная запись", CardSource.Manual))
            assertTrue(repo.setCardTitle(CardId("missing"), "Текст пропавшей карточки"))

            server.floor = 12
            server.head = 12
            server.set(DownloadEntity.CARD, kept.copy(columnId = "later", description = "Удалённое описание"))
            server.set(DownloadEntity.CARD, removed.copy(deletedAt = 12))
            server.remove(DownloadEntity.CARD, "missing")
            var editedDuringRead = false
            server.onSnapshot = { entity ->
                if (entity == DownloadEntity.CARD && !editedDuringRead) {
                    editedDuringRead = true
                    assertEquals("10", db.boardDao().meta(RoomRevisionDownload.CURSOR))
                    assertTrue(repo.setCardDescription(CardId("kept"), "Правка во время загрузки"))
                    server.head = 13
                }
            }

            assertEquals(BoardDownloadResult.UpToDate(13), db.downloader(server).download())
            assertEquals(1, server.changedSnapshots)
            assertEquals(listOf(10L, 10L, 13L), server.revisionRequests)
            val board = assertNotNull(repo.observeBoard(ProjectId("project")).first())
            val card = board.columns.single { it.id.value == "later" }.cards.single()
            assertEquals("Последний текст", card.title)
            assertEquals("Правка во время загрузки", card.description)
            assertTrue(board.columns.flatMap { it.cards }.none { it.id.value == "removed" })
            assertTrue(board.columns.flatMap { it.cards }.none { it.id.value == "missing" })
            assertTrue(repo.search("Правка").any { it.title == "Последний текст" })
            assertTrue(repo.search("черновик").isEmpty())
            assertNotNull(repo.observeBoard(legacyProject).first())
            val packets = db.syncQueueDao().forWorkspace(AccountA, WorkspaceA)
            assertEquals(6, packets.size)
            assertTrue(packets.all { it.state == "pending" })
            assertTrue(packets.first().payload.contains("Неотправленный черновик"))
            val history = db.boardDao().operationsFor("removed")
            assertEquals("Неотправленный черновик", history.single().value)

            db.close()
            db = open()
            assertEquals(BoardDownloadResult.UpToDate(13), db.downloader(server).download())
            assertEquals(packets, db.syncQueueDao().forWorkspace(AccountA, WorkspaceA))
            assertEquals(history, db.boardDao().operationsFor("removed"))
            assertNotNull(db.syncDownloadDao().card("removed")?.deletedAt)
            assertNotNull(db.syncDownloadDao().card("missing")?.deletedAt)
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun incomingDeleteWinsOverAPendingEditAndInvalidWorkspaceRollsBackTheWholeGroup() = runTest {
        val server = DownloadTestServer()
        val card = remoteCard("test-card", "custom")
        server.seedBoard(listOf(card))
        val db = inMemoryDatabase()
        try {
            val download = db.downloader(server)
            val repo = db.repo()
            assertEquals(BoardDownloadResult.UpToDate(10), download.download())
            assertTrue(repo.setCardTitle(CardId(card.id), "Локальный текст"))
            val queued = db.syncQueueDao().forWorkspace(AccountA, WorkspaceA)
            server.head = 12
            server.events = listOf(
                event(11, 0, 1, DownloadEntity.CARD, card.id, null),
                event(12, 0, 1, DownloadEntity.CARD, "alien", null, workspace = WorkspaceB),
            )
            assertEquals(BoardDownloadResult.Failure.InvalidResponse, download.download())
            assertEquals("10", db.boardDao().meta(RoomRevisionDownload.CURSOR))
            assertEquals("Локальный текст", repo.observeBoard(ProjectId("project")).first()!!.columns.flatMap { it.cards }.single().title)

            server.head = 11
            server.events = server.events.take(1)
            assertEquals(BoardDownloadResult.UpToDate(11), download.download())
            assertTrue(repo.observeBoard(ProjectId("project")).first()!!.columns.flatMap { it.cards }.isEmpty())
            assertEquals(queued, db.syncQueueDao().forWorkspace(AccountA, WorkspaceA))

            server.head = 10
            assertEquals(BoardDownloadResult.Failure.CursorAhead, download.download())
            server.head = 12
            assertEquals(BoardDownloadResult.Failure.RevisionGap, download.download())
            assertEquals("11", db.boardDao().meta(RoomRevisionDownload.CURSOR))
        } finally {
            db.close()
        }
    }

    @Test
    fun namedLabelCollisionReusesTheServerIdAndPreservesLegacyRowsAndThePacket() = runTest {
        val server = DownloadTestServer()
        val card = remoteCard("shared-card", "custom")
        server.seedBoard(listOf(card))
        val db = inMemoryDatabase()
        try {
            val legacy = card.copy(title = "Старый локальный текст")
            db.syncDownloadDao().put(legacy)
            val download = db.downloader(server)
            assertEquals(BoardDownloadResult.UpToDate(10), download.download())
            val backup = db.syncDownloadDao().row(SyncDownloadRow.LEGACY, DownloadEntity.CARD.wireName, card.id)?.data
            assertEquals(legacy, downloadJson.decodeFromString<CardEntity>(assertNotNull(backup)))
            val repo = db.repo()
            assertTrue(repo.createAndAssignLabel(CardId(card.id), "Срочно"))
            val packet = db.syncQueueDao().forWorkspace(AccountA, WorkspaceA).single()
            val canonical = LabelEntity("canonical-label", "Срочно", "срочно", 1, 1, null)
            server.set(DownloadEntity.LABEL, canonical)
            server.floor = 11
            server.head = 11

            assertEquals(BoardDownloadResult.UpToDate(11), download.download())
            val board = assertNotNull(repo.observeBoard(ProjectId("project")).first())
            val visibleCard = board.columns.flatMap { it.cards }.single()
            assertEquals(listOf(canonical.id), visibleCard.labelIds.map { it.value })
            assertEquals(listOf(canonical.id), board.labels.map { it.id.value })
            assertEquals(packet, db.syncQueueDao().forWorkspace(AccountA, WorkspaceA).single())
        } finally {
            db.close()
        }
    }

    @Test
    fun snapshotReplaysReturningAnArchivedCardToTheCurrentWeekAsOpen() = runTest {
        val server = DownloadTestServer()
        val card = remoteCard("archived-card", "custom").copy(
            isDone = true,
            doneAt = 3,
            archivedWeekStart = "2026-11-23",
            archivedSortKey = "archived",
        )
        server.seedBoard(listOf(card))
        server.set(DownloadEntity.COLUMN, ColumnEntity("current", "project", "Текущая", "current_week", "c", 1, 1, null))
        val db = inMemoryDatabase()
        try {
            val download = db.downloader(server)
            assertEquals(BoardDownloadResult.UpToDate(10), download.download())
            assertEquals(ReturnArchivedCardResult.Returned, db.repo().returnArchivedCard(CardId(card.id)))
            server.set(DownloadEntity.CARD, card.copy(title = "Название с сервера"))
            server.floor = 11
            server.head = 11
            assertEquals(BoardDownloadResult.UpToDate(11), download.download())
            val restored = assertNotNull(db.syncDownloadDao().card(card.id))
            assertEquals("Название с сервера", restored.title)
            assertEquals("current", restored.columnId)
            assertFalse(restored.isDone)
            assertNull(restored.doneAt)
            assertNull(restored.archivedWeekStart)
        } finally {
            db.close()
        }
    }

    @Test
    fun version17MigratesAndStopsAnInFlightDownloadWhenTheProfileEnds() = runTest {
        val dir = Files.createTempDirectory("assister-y04-migration")
        val file = dir.resolve("profile.db").toString()
        fun open() = buildAssisterDatabase(file, Dispatchers.IO)
        var db = open()
        val profileJob = Job()
        try {
            val repo = db.repo()
            val original = assertNotNull(repo.addInboxCard("Старая карточка", CardSource.Manual))
            val queued = db.syncQueueDao().forWorkspace(AccountA, WorkspaceA)
            val history = db.boardDao().operationsFor(original.value)
            db.close()
            DriverManager.getConnection("jdbc:sqlite:" + file).use { connection ->
                connection.createStatement().use { sql ->
                    sql.execute("DROP TABLE sync_download_rows")
                    sql.execute("PRAGMA user_version = 17")
                }
            }
            db = open()
            assertEquals(queued, db.syncQueueDao().forWorkspace(AccountA, WorkspaceA))
            assertEquals(history, db.boardDao().operationsFor(original.value))
            assertEquals("Старая карточка", db.repo().observeInbox().first().single().title)
            val server = DownloadTestServer()
            val started = CompletableDeferred<Unit>()
            server.onSnapshot = { started.complete(Unit); awaitCancellation() }
            val run = async { db.downloader(server, profileJob = profileJob).download() }
            started.await()
            profileJob.cancelAndJoin()
            assertFailsWith<CancellationException> { run.await() }
            assertNull(db.boardDao().meta(RoomRevisionDownload.CURSOR))
            assertEquals(queued, db.syncQueueDao().forWorkspace(AccountA, WorkspaceA))
        } finally {
            profileJob.cancelAndJoin()
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun localAndUnconfirmedProfilesCannotFetchAndDifferentAccountsHaveSeparateCursors() = runTest {
        val serverA = DownloadTestServer()
        val serverB = DownloadTestServer(WorkspaceB, head = 25)
        serverA.seedBoard(listOf(remoteCard("first", null)))
        serverB.seedBoard(listOf(remoteCard("second", null)))
        val first = inMemoryDatabase()
        val second = inMemoryDatabase()
        val local = inMemoryDatabase()
        try {
            assertEquals(BoardDownloadResult.Failure.ProfileUnavailable, local.downloader(serverA, DatabaseProfile.Local).download())
            assertEquals(BoardDownloadResult.Failure.ProfileUnavailable, local.downloader(serverA, DatabaseProfile.Cloud(AccountA)).download())
            assertFalse(serverA.snapshotWasRead)
            assertEquals(BoardDownloadResult.UpToDate(10), first.downloader(serverA).download())
            val cloudB = DatabaseProfile.Cloud(AccountB, WorkspaceB)
            assertEquals(BoardDownloadResult.UpToDate(25), second.downloader(serverB, cloudB).download())
            assertEquals("first", first.repo().observeInbox().first().single().id.value)
            assertEquals("second", second.repo(cloudB).observeInbox().first().single().id.value)
            assertEquals(BoardDownloadResult.Failure.LocalStorage, first.downloader(serverB, cloudB).download())
            assertEquals("10", first.boardDao().meta(RoomRevisionDownload.CURSOR))
        } finally {
            first.close()
            second.close()
            local.close()
        }
    }
}

internal const val AccountA = "51000000-0000-4000-8000-000000000001"
internal const val AccountB = "51000000-0000-4000-8000-000000000002"
internal const val WorkspaceA = "61000000-0000-4000-8000-000000000001"
internal const val WorkspaceB = "61000000-0000-4000-8000-000000000002"

internal fun AssisterDatabase.repo(profile: DatabaseProfile = DatabaseProfile.Cloud(AccountA, WorkspaceA)) =
    RoomBoardRepository(boardDao(), FixedClock(), checklistDao(), labelDao(), cardLinkDao(), commentDao(), profile)

private fun AssisterDatabase.downloader(
    server: DownloadTestServer,
    profile: DatabaseProfile = DatabaseProfile.Cloud(AccountA, WorkspaceA),
    profileJob: Job? = null,
) = ProfileRevisionDownload(
    profile, this, FixedClock(), downloadDispatchers(profileJob), AccountSyncAccess { "token" },
    RevisionPageClient(RevisionPageTransport(server::revision)), SnapshotPageClient(SnapshotPageTransport(server::snapshot)),
)

internal fun downloadDispatchers(job: Job? = null) = object : AppDispatchers {
    override val main = Dispatchers.Default
    override val mainImmediate = Dispatchers.Default
    override val io = Dispatchers.IO
    override val default = Dispatchers.Default
    override val profileJob = job
}

private fun remoteCard(id: String, column: String?) = CardEntity(
    id, column, "Server card " + id, "", "s-" + id, false, null, null, 0, null, 1, 1, null,
)

private inline fun <reified T> json(row: T): JsonObject = downloadJson.decodeFromString(downloadJson.encodeToString(row))

private fun event(
    revision: Long, index: Int, count: Int, type: DownloadEntity, id: String, data: JsonObject?,
    workspace: String = WorkspaceA,
) = buildJsonObject {
    put("revision", revision)
    put("workspace_id", workspace)
    put("operation_id", "71000000-0000-4000-8000-000000000001")
    put("event_index", index)
    put("event_count", count)
    put("entity_type", type.wireName)
    put("entity_id", id)
    put("action", if (data == null) "delete" else "upsert")
    put("data", data ?: JsonNull)
}

private class DownloadTestServer(private val workspace: String = WorkspaceA, var head: Long = 10) {
    var floor = 0L
    var events = emptyList<JsonObject>()
    var disconnectAfter: Long? = null
    val revisionRequests = mutableListOf<Long>()
    var historyPage: ((Long) -> SyncRpcResponse)? = null
    var snapshotWasRead = false
    var changedSnapshots = 0
    var onSnapshot: suspend (DownloadEntity) -> Unit = {}
    private val rows = mutableMapOf<DownloadEntity, MutableMap<String, JsonObject>>()

    init {
        set(DownloadEntity.WORKSPACE, buildJsonObject {
            put("id", workspace)
            put("time_zone", "Europe/Minsk")
            put("pending_time_zone", JsonNull)
            put("pending_time_zone_from", JsonNull)
        })
    }

    fun seedBoard(cards: List<CardEntity>) {
        set(DownloadEntity.PROJECT, ProjectEntity("project", "Удалённый проект", "p", false, "green", 1, 1, null))
        set(DownloadEntity.COLUMN, ColumnEntity("custom", "project", "На сейчас", "custom", "a", 1, 1, null))
        set(DownloadEntity.COLUMN, ColumnEntity("later", "project", "Позже", "later", "b", 1, 1, null))
        cards.forEach { set(DownloadEntity.CARD, it) }
    }

    inline fun <reified T> set(entity: DownloadEntity, value: T) {
        val data = json(value)
        rows.getOrPut(entity) { mutableMapOf() }[data.text("id")] = data
    }

    fun remove(entity: DownloadEntity, id: String) {
        rows[entity]?.remove(id)
    }

    fun revision(body: String, token: String): SyncRpcResponse {
        assertEquals("token", token)
        val request = downloadJson.decodeFromString<JsonObject>(body)
        val after = request.number("p_after")
        revisionRequests.add(after)
        if (after == disconnectAfter) error("network connection interrupted")
        if (after < floor) return errorResponse(410, "revision_cursor_expired")
        if (after > head) return errorResponse(409, "revision_cursor_ahead")
        val selected = events.filter { it.number("revision") > after }.take(request.number("p_limit").toInt())
        if (after < head && selected.firstOrNull()?.number("revision") != after + 1) return errorResponse(409, "revision_gap")
        return SyncRpcResponse(200, JsonArray(selected).toString())
    }

    suspend fun snapshot(body: String, token: String): SyncRpcResponse {
        assertEquals("token", token)
        snapshotWasRead = true
        val request = downloadJson.decodeFromString<JsonObject>(body)
        assertEquals(workspace, request.text("p_workspace"))
        if (request.text("p_entity_type") == "history") {
            historyPage?.let { return it(request.text("p_after_id").toLong()) }
            return SyncRpcResponse(200, """{"version":1,"workspace_id":"$workspace","revision":$head,"rows":[]}""")
        }
        val entity = DownloadEntity.fromWire(request.text("p_entity_type"))
        onSnapshot(entity)
        val expected = request.optionalLong("p_revision")
        if (expected != null && expected != head) {
            changedSnapshots++
            return errorResponse(409, "snapshot_revision_changed")
        }
        val after = request.optionalText("p_after_id")
        val selected = rows[entity].orEmpty().toSortedMap().entries
            .filter { after == null || it.key > after }
            .take(request.number("p_limit").toInt())
        return SyncRpcResponse(200, buildJsonObject {
            put("version", 1)
            put("workspace_id", workspace)
            put("revision", head)
            put("rows", JsonArray(selected.map { row ->
                buildJsonObject {
                    put("id", row.key)
                    put("data", row.value)
                    put("delete_operation_id", JsonNull)
                }
            }))
        }.toString())
    }

    private fun errorResponse(status: Int, message: String) = SyncRpcResponse(status, buildJsonObject {
        put("code", "PT" + status)
        put("message", message)
    }.toString())
}

class ProfileSyncCoordinatorTest {
    private val cloud = DatabaseProfile.Cloud(AccountA, WorkspaceA)
    private val server = DownloadTestServer().apply {
        seedBoard(listOf(remoteCard("one", "custom"), remoteCard("two", "custom")))
    }

    private fun AssisterDatabase.sync(job: Job? = null, sender: OperationTransport) =
        ProfileSyncCoordinator(cloud, this, FixedClock(), downloader(server, cloud, job), AccountSyncAccess { "token" }, sender)

    private val week = kotlinx.datetime.LocalDate(2026, 12, 14)

    private suspend fun AssisterDatabase.createRecurringInstance(): CardEntity {
        val template = remoteCard("template", "custom").copy(recurrenceId = "template")
        server.set(DownloadEntity.CARD, template)
        assertEquals(BoardDownloadResult.UpToDate(10), downloader(server).download())
        assertEquals(1, repo().materializeRecurringCards(week))
        return assertNotNull(syncDownloadDao().recurringCard(template.id, week.toString()))
    }

    private fun publishInstance(card: CardEntity) {
        server.head = 11
        server.events = listOf(event(11, 0, 1, DownloadEntity.CARD, card.id, json(card)))
    }

    private fun duplicateReceipt() =
        SyncRpcResponse(200, """{"status":"duplicate","existing_card_id":"other-device"}""")

    @Test fun recurringDuplicateForAnotherWeekStaysPending() = runTest {
        val db = inMemoryDatabase()
        try {
            val local = db.createRecurringInstance()
            publishInstance(local.copy(id = "other-device", recurrenceWeekStart = "2026-12-07"))
            val report = db.sync { _, _, _ -> duplicateReceipt() }.synchronize()
            assertNull(report.failure)
            assertEquals(1, report.pending)
            assertEquals(1, report.deferred)
            assertEquals(local.id, db.syncDownloadDao().recurringCard("template", week.toString())?.id)
        } finally {
            db.close()
        }
    }

    @Test fun checklistEditDuringRecurringUploadProtectsBothPackets() = runTest {
        val db = inMemoryDatabase()
        try {
            server.set(DownloadEntity.CHECKLIST_ITEM, ChecklistItemEntity("item", "template", "Шаг", "a", false, 1, 1, null))
            val local = db.createRecurringInstance()
            val item = db.checklistDao().observeItems(local.id).first().single()
            val report = db.sync { _, _, _ ->
                assertTrue(db.repo().setChecklistItemDone(ChecklistItemId(item.id), true))
                publishInstance(local.copy(id = "other-device"))
                duplicateReceipt()
            }.synchronize()
            assertNull(report.failure)
            assertEquals(0, report.accepted)
            assertEquals(2, report.pending)
            assertEquals(1, report.deferred)
        } finally {
            db.close()
        }
    }

    @Test fun recurringDuplicateRequiresServerConfirmationAndStopsRetrying() = runTest {
        val db = inMemoryDatabase()
        try {
            val local = db.createRecurringInstance()
            val canonical = local.copy(id = "other-device")
            var calls = 0
            val sync = db.sync { _, _, _ ->
                calls++
                if (calls == 2) {
                    // The other client won the race after the initial pull.
                    publishInstance(canonical)
                }
                duplicateReceipt()
            }
            assertEquals(1, sync.synchronize().pending)
            val report = sync.synchronize()
            assertNull(report.failure)
            assertEquals(1, report.accepted)
            assertEquals(0, report.pending)
            assertEquals(0, report.deferred)
            assertEquals(0, sync.synchronize().accepted)
            assertEquals(2, calls)
            assertEquals(canonical.id, db.syncDownloadDao().recurringCard("template", week.toString())?.id)
        } finally {
            db.close()
        }
    }

    @Test fun recurringCollisionKeepsOneVisibleInstanceAndProtectsPendingEdits() = runTest {
        val db = inMemoryDatabase()
        try {
            val local = db.createRecurringInstance()
            val repo = db.repo()
            assertTrue(repo.setCardDescription(CardId(local.id), "Правка без сети"))
            val pending = db.syncQueueDao().forWorkspace(AccountA, WorkspaceA)
            assertEquals(2, pending.size)

            val canonical = local.copy(id = "other-device")
            publishInstance(canonical)
            val sync = db.sync { rpc, _, _ ->
                assertEquals("y01_create_recurring_instance", rpc)
                duplicateReceipt()
            }
            repeat(2) {
                val report = sync.synchronize()
                assertNull(report.failure)
                assertEquals(2, report.pending)
                assertEquals(pending, db.syncQueueDao().forWorkspace(AccountA, WorkspaceA))
                assertEquals(0, repo.materializeRecurringCards(week))
                val cards = db.boardDao().observeCards("project").first()
                assertEquals(canonical.id, cards.single { it.recurrenceWeekStart == week.toString() }.id)
            }
        } finally {
            db.close()
        }
    }

    @Test fun sameAccountCanDownloadServerDataAfterLogoutWhileOldGraphStaysBlocked() = runTest {
        val db = inMemoryDatabase()
        try {
            val previous = db.downloader(server, cloud)
            assertTrue(previous.download() is BoardDownloadResult.UpToDate)
            assertFalse(previous.pauseAndCheckQueue(kotlinx.coroutines.flow.flowOf(emptyList())))
            server.set(DownloadEntity.CARD, remoteCard("one", "custom").copy(title = "После выхода"))
            server.floor = 11
            server.head = 11
            assertFailsWith<CancellationException> { previous.download() }
            val reopened = db.downloader(server, DatabaseProfile.Cloud(AccountA, WorkspaceA))
            assertEquals(BoardDownloadResult.UpToDate(11), reopened.download())
            assertEquals("После выхода", db.syncDownloadDao().card("one")?.title)
        } finally {
            db.close()
        }
    }

    @Test fun offlineExitDiscardsOnlyLocalCreationBeforeFirstDownload() = runTest {
        val db = inMemoryDatabase()
        try {
            val profile = DatabaseProfile.Cloud(AccountA)
            val added = assertNotNull(db.repo(profile).addInboxCard("Offline", CardSource.Manual))
            val download = db.downloader(server, profile)
            val sync = RoomSyncRepository(db, profile, app.assister.core.auth.LocalOnlyAccountController,
                db.sync { _, _, _ -> error("Offline") }, FixedClock(), downloadDispatchers())
            val ids = sync.changes().first().map { it.id }.toSet()
            assertEquals(1, ids.size)
            assertTrue(download.pauseAndCheckQueue(sync.changes()))
            assertTrue(download.discardBeforeExit(ids) { true })
            assertNull(db.syncDownloadDao().card(added.value))
            assertTrue(sync.changes().first().isEmpty())
        } finally { db.close() }
    }

    @Test fun discardRequiresExactQueueAndRestoresServerStateAcrossRestart() = runTest {
        val dir = Files.createTempDirectory("assister-h09")
        val file = dir.resolve("profile.db").toString()
        val db = buildAssisterDatabase(file, Dispatchers.IO)
        val original = remoteCard("one", "custom")
        try {
            val download = db.downloader(server, cloud)
            assertTrue(download.download() is BoardDownloadResult.UpToDate)
            val repo = db.repo(cloud)
            assertTrue(repo.setCardTitle(CardId("one"), "Черновик"))
            assertNotNull(repo.addInboxCard("Локальная", CardSource.Manual))
            val queue = db.syncQueueDao()
            val packets = queue.outstandingForExit(AccountA)
            val ids = packets.map { it.operationId }.toSet()
            assertEquals(2, ids.size)
            val added = OperationUpload(packets.last()).targets.single()
            assertTrue(db.boardDao().operationsFor(added).isNotEmpty())
            assertEquals(1, queue.markRejected(AccountA, WorkspaceA, packets.first().operationId, "denied"))
            val reviewed = queue.outstandingForExit(AccountA)
            val changes = RoomSyncRepository(db, cloud, app.assister.core.auth.LocalOnlyAccountController,
                db.sync { _, _, _ -> error("Offline") }, FixedClock(), downloadDispatchers())
            assertEquals(ids, changes.changes().first().map { it.id }.toSet())
            assertTrue(download.pauseAndCheckQueue(changes.changes()))
            assertFalse(download.discardBeforeExit(ids.drop(1).toSet() + "stale") { error("Stale consent") })
            assertFalse(download.discardBeforeExit(ids) { false })
            assertEquals(reviewed, queue.outstandingForExit(AccountA))
            assertEquals("Черновик", db.syncDownloadDao().card("one")?.title)
            assertTrue(download.discardBeforeExit(ids) { true })
            assertFalse(download.discardBeforeExit(ids) { error("Already cleared") })
            assertTrue(changes.changes().first().isEmpty())
            assertNull(db.syncDownloadDao().card(added))
            assertTrue(db.boardDao().operationsFor(added).isEmpty())
        } finally { db.close() }
        val reopened = buildAssisterDatabase(file, Dispatchers.IO)
        try {
            assertEquals(original.title, reopened.syncDownloadDao().card("one")?.title)
            assertNotNull(reopened.syncDownloadDao().card("two"))
            assertTrue(reopened.syncQueueDao().outstandingForExit(AccountA).isEmpty())
        } finally { reopened.close(); dir.toFile().deleteRecursively() }
    }

    @Test fun twoClientsCatchUpAfterMissedBroadcast() = kotlinx.coroutines.runBlocking<Unit> {
        val first = inMemoryDatabase()
        val second = inMemoryDatabase()
        val controller = object : AccountController {
            override val status = MutableStateFlow<AccountStatus>(AccountStatus.SignedIn(AccountA, "test@example.org"))
            override fun signIn(email: String, password: String) = Unit
            override fun signOut(scope: app.assister.core.auth.SignOutScope) = Unit
        }
        val events = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        fun client(db: AssisterDatabase): RoomSyncRepository {
            val profile = DatabaseProfile.Cloud(AccountA, WorkspaceA)
            val coordinator = ProfileSyncCoordinator(profile, db, FixedClock(), db.downloader(server, profile),
                AccountSyncAccess { "token" }, { rpc, body, token ->
                    if (rpc == "y02_read_changes") server.revision(body, token) else {
                        assertEquals("y01_set_card_text", rpc)
                        val card = requireNotNull(db.syncDownloadDao().card("one"))
                        server.head++
                        server.events += event(server.head, 0, 1, DownloadEntity.CARD, card.id, json(card))
                        SyncRpcResponse(200, "\"accepted\"")
                    }
                }, RevisionSignals { _, _ -> events })
            return RoomSyncRepository(db, profile, controller, coordinator, FixedClock(), downloadDispatchers())
        }
        val a = client(first)
        val b = client(second)
        var receiver: Job? = null
        try {
            kotlinx.coroutines.withTimeout(20_000) {
                assertEquals(SyncOutcome.Success, a.synchronize())
                assertEquals(SyncOutcome.Success, b.synchronize())
                b.setAutomatic(true)
                receiver = async { b.monitorAutomatic() }
                events.subscriptionCount.first { it == 1 }
                assertTrue(first.repo().setCardDescription(CardId("one"), "first"))
                assertEquals(SyncOutcome.Success, a.synchronize())
                events.emit(Unit)
                events.emit(Unit)
                b.history().first { it.firstOrNull()?.revision == 11L }
                assertEquals("first", second.syncDownloadDao().card("one")?.description)
                receiver?.cancelAndJoin()
                assertTrue(first.repo().setCardDescription(CardId("one"), "missed"))
                assertEquals(SyncOutcome.Success, a.synchronize())
                events.emit(Unit)
                receiver = async { client(second).monitorAutomatic() }
                b.history().first { it.firstOrNull()?.revision == 12L }
                assertEquals("missed", second.syncDownloadDao().card("one")?.description)
                assertEquals(3, b.history().first().size)
                receiver?.cancelAndJoin()
            }
        } finally {
            receiver?.cancelAndJoin()
            first.close()
            second.close()
        }
    }

    @Test fun automaticExchangeFollowsProfileQueueAndRemoteCursor() = kotlinx.coroutines.runBlocking {
        val db = inMemoryDatabase()
        val notifications = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val controller = object : AccountController {
            override val status = MutableStateFlow<AccountStatus>(AccountStatus.SignedIn(AccountA, "test@example.org"))
            override fun signIn(email: String, password: String) = Unit
            override fun signOut(scope: app.assister.core.auth.SignOutScope) = Unit
        }
        val sync = ProfileSyncCoordinator(cloud, db, FixedClock(), db.downloader(server, cloud),
            AccountSyncAccess { "token" }, { rpc, body, token ->
                if (rpc == "y02_read_changes") server.revision(body, token)
                else SyncRpcResponse(200, "\"accepted\"")
            }, RevisionSignals { owner, _ -> assertEquals(AccountA, owner); notifications })
        val repo = RoomSyncRepository(db, cloud, controller, sync, FixedClock(), downloadDispatchers())
        val monitor = async { repo.monitorAutomatic() }
        try {
            kotlinx.coroutines.withTimeout(15_000) {
                assertFalse(repo.status().first().automatic)
                repo.setAutomatic(true)
                repo.history().first { it.size == 1 }
                assertEquals(10L, repo.status().first().revision)
                val card = remoteCard("other", "custom")
                publishInstance(card)
                repeat(3) { notifications.emit(Unit) }
                repo.history().first { it.size == 2 }
                assertEquals(card.title, db.syncDownloadDao().card(card.id)?.title)
                assertTrue(db.repo().setCardDescription(CardId("one"), "auto"))
                repo.history().first { it.firstOrNull()?.accepted == 1 }
                assertEquals(3, repo.history().first().size)
                assertTrue(repo.changes().first().isEmpty())
                cloud.signingOut.value = true
                notifications.subscriptionCount.first { it == 0 }
                cloud.signingOut.value = false
                notifications.subscriptionCount.first { it == 1 }
                controller.status.value = AccountStatus.SignedIn(AccountB, "other@example.org")
                notifications.subscriptionCount.first { it == 0 }
                controller.status.value = AccountStatus.SignedIn(AccountA, "test@example.org")
                notifications.subscriptionCount.first { it == 1 }
                repo.setAutomatic(false)
                notifications.subscriptionCount.first { it == 0 }
                assertEquals(SyncOutcome.Success, repo.synchronize())
            }
        } finally {
            monitor.cancelAndJoin()
            db.close()
        }
    }

    @Test fun logoutStopsInFlightSyncAndProtectsUnsentChangesUntilRetry() = runTest {
        val db = inMemoryDatabase()
        val job = Job()
        try {
            val download = db.downloader(server, cloud, job)
            val sync = ProfileSyncCoordinator(cloud, db, FixedClock(), download, AccountSyncAccess { "token" }, { _, _, _ -> error("Unexpected upload") })
            val repo = RoomSyncRepository(db, cloud, app.assister.core.auth.LocalOnlyAccountController,
                sync, FixedClock(), downloadDispatchers(job))
            val changes = app.assister.domain.api.usecase.ObserveUnsentChangesUseCase { repo.changes() }
            val started = CompletableDeferred<Unit>()
            server.onSnapshot = { started.complete(Unit); awaitCancellation() }
            val request = async { sync.synchronize() }
            started.await()
            assertFalse(download.pauseAndCheckQueue(changes()))
            assertFailsWith<CancellationException> { request.await() }
            assertFailsWith<CancellationException> { sync.synchronize() }
            assertFailsWith<CancellationException> { db.repo(cloud).addInboxCard("Blocked", CardSource.Manual) }
            assertNull(db.boardDao().meta(RoomRevisionDownload.CURSOR))
            download.resumeAfterBlockedExit()
            assertNotNull(db.repo(cloud).addInboxCard("Keep", CardSource.Manual))
            val pending = changes().first().single()
            assertTrue(download.pauseAndCheckQueue(changes()))
            download.resumeAfterBlockedExit()
            assertEquals(pending, changes().first().single())
        } finally {
            job.cancelAndJoin()
            db.close()
        }
    }

    @Test fun missingColumnRequiresConfirmationAndCreatesOneInboxCard() = runTest {
        val db = inMemoryDatabase()
        try {
            val receipt = """{"status":"card_deleted","card_id":"one","column_id":"gone","title":"Title","deleted_at":3}"""
            val sync = db.sync { _, _, _ -> SyncRpcResponse(200, kotlinx.serialization.json.JsonPrimitive(receipt).toString()) }
            val repo = RoomSyncRepository(db, cloud, app.assister.core.auth.LocalOnlyAccountController,
                sync, FixedClock(), downloadDispatchers())
            repo.synchronize()
            assertTrue(db.repo().setCardDescription(CardId("one"), "first\nsecond"))
            repo.synchronize()
            val id = repo.changes().first().single().id
            assertEquals(ConflictResult.ConfirmInbox, repo.resolve(id, ConflictAction.Create))
            assertTrue(db.boardDao().observeInbox().first().isEmpty())
            repeat(2) { assertEquals(ConflictResult.Finished, repo.resolve(id, ConflictAction.CreateInInbox)) }
            val card = db.boardDao().observeInbox().first().single()
            assertEquals("Title", card.title)
            assertEquals("first\nsecond", card.description)
            assertEquals(2, db.syncQueueDao().countState(AccountA, WorkspaceA, "pending"))
        } finally {
            db.close()
        }
    }

    @Test
    fun diagnosticsFollowOfflineRejectionRetryAndProfileIsolation() = runTest {
        val db = inMemoryDatabase()
        try {
            var attempts = 0
            val sync = db.sync { _, _, _ ->
                when (++attempts) {
                    1 -> throw SyncConnectionFailure()
                    2 -> SyncRpcResponse(200, "\"conflict\"")
                    else -> SyncRpcResponse(200, "\"accepted\"")
                }
            }
            val controller = object : AccountController {
                override val status = MutableStateFlow<AccountStatus>(AccountStatus.SignedIn(AccountA, "test@example.org"))
                override fun signIn(email: String, password: String) = Unit
                override fun signOut(scope: app.assister.core.auth.SignOutScope) = Unit
            }
            val repo = RoomSyncRepository(db, cloud, controller, sync, FixedClock(), downloadDispatchers())
            assertNull(repo.status().first().revision)
            repo.synchronize()
            assertEquals(10L, repo.status().first().revision)
            assertTrue(db.repo().setCardDescription(CardId("one"), "private body"))
            val edit = repo.changes().first().single()
            assertEquals("Изменение описания", edit.action)
            assertEquals(SyncOutcome.Offline, repo.synchronize())
            assertEquals(SyncOutcome.Offline, repo.history().first().first().outcome)
            assertEquals(edit, repo.changes().first().single())
            assertEquals(SyncOutcome.Rejected, repo.synchronize())
            assertEquals("conflict", repo.changes().first().single().rejection)
            repo.retry(edit.id)
            assertTrue(repo.changes().first().isEmpty())
            val history = repo.history().first()
            assertEquals(4, history.size)
            assertEquals(1, history.first().accepted)
            assertFalse(history.toString().contains("private body"))
            controller.status.value = AccountStatus.SignedIn(AccountB, "foreign@example.org")
            assertNull(repo.status().first().email)
            val local = RoomSyncRepository(db, DatabaseProfile.Local, controller, sync, FixedClock(), downloadDispatchers())
            assertTrue(local.status().first().local)
            assertTrue(local.history().first().isEmpty())
            assertTrue(local.changes().first().isEmpty())
        } finally { db.close() }
    }


    @Test
    fun rejectsOneDefersItsSuccessorAndRetriesInOriginalOrder() = runTest {
        val db = inMemoryDatabase()
        try {
            val attempts = mutableListOf<String>()
            val sync = db.sync { _, body, _ ->
                attempts.add(downloadJson.decodeFromString<JsonObject>(body).text("p_value"))
                if (attempts.size == 1) SyncRpcResponse(200, "\"conflict\"") else SyncRpcResponse(200, "\"accepted\"")
            }
            assertEquals(10L, sync.synchronize().revision)
            val repo = db.repo()
            assertTrue(repo.setCardDescription(CardId("one"), "first"))
            assertTrue(repo.setCardDescription(CardId("one"), "second"))
            assertTrue(repo.setCardDescription(CardId("two"), "other"))
            val packets = db.syncQueueDao().forWorkspace(AccountA, WorkspaceA)
            val error = SyncRejection(packets.first().operationId, "conflict")
            assertEquals(SyncReport(1, 1, 1, 10, deferred = 1, firstRejections = listOf(error)), sync.synchronize())
            assertEquals(listOf("first", "other"), attempts)
            assertEquals("conflict", db.syncQueueDao().forWorkspace(AccountA, WorkspaceA).first().failureCode)
            assertEquals(SyncReport(accepted = 2, revision = 10), sync.retry(packets.first().operationId))
            assertEquals(listOf("first", "other", "first", "second"), attempts)
            assertTrue(sync.retry(packets.first().operationId).retryUnavailable)
        } finally {
            db.close()
        }
    }

    @Test
    fun competingClickAndLateEditDoNotExtendSessionAndProfileCloseCancelsUpload() = runTest {
        val db = inMemoryDatabase()
        val job = Job()
        try {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val sync = db.sync(job) { _, _, _ ->
                started.complete(Unit)
                release.await()
                SyncRpcResponse(200, "\"accepted\"")
            }
            assertEquals(10L, sync.synchronize().revision)
            val repo = db.repo()
            assertTrue(repo.setCardDescription(CardId("one"), "first"))
            val first = async { sync.synchronize() }
            started.await()
            assertTrue(sync.synchronize().busy)
            assertTrue(repo.setCardDescription(CardId("one"), "later"))
            release.complete(Unit)
            assertEquals(SyncReport(accepted = 1, pending = 1, revision = 10), first.await())
            assertEquals("later", db.syncDownloadDao().card("one")?.description)
            val sending = CompletableDeferred<Unit>()
            val next = db.sync(job) { _, _, _ ->
                sending.complete(Unit)
                awaitCancellation()
            }
            val request = async { next.synchronize() }
            sending.await()
            job.cancelAndJoin()
            assertFailsWith<CancellationException> { request.await() }
            assertEquals(1, db.syncQueueDao().countState(AccountA, WorkspaceA, "pending"))
        } finally {
            job.cancelAndJoin()
            db.close()
        }
    }

    @Test
    fun finalReadFailureKeepsUuidAcrossRestart() = runTest {
        val dir = Files.createTempDirectory("assister-y05")
        fun open() = buildAssisterDatabase(dir.resolve("profile.db").toString(), Dispatchers.IO)
        var db = open()
        val bodies = mutableListOf<String>()
        val sender = OperationTransport { _, body, _ ->
            bodies.add(body)
            if (bodies.size == 1) server.disconnectAfter = 10
            SyncRpcResponse(200, "\"accepted\"")
        }
        try {
            val sync = db.sync(sender = sender)
            assertEquals(10L, sync.synchronize().revision)
            assertTrue(db.repo().setCardDescription(CardId("one"), "saved"))
            assertEquals(BoardDownloadResult.Failure.RetryLater, sync.synchronize().failure)
            db.close()
            db = open()
            assertEquals("saved", db.syncDownloadDao().card("one")?.description)
            server.disconnectAfter = null
            assertEquals(SyncReport(accepted = 1, revision = 10), db.sync(sender = sender).synchronize())
            assertEquals(listOf(bodies.first(), bodies.first()), bodies)
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun sendsAtMost500AndResumesOnlyOnAnotherCall() = runTest {
        val db = inMemoryDatabase()
        try {
            var sent = 0
            val sync = db.sync { _, body, _ ->
                assertEquals((sent++).toString(), downloadJson.decodeFromString<JsonObject>(body).text("p_value"))
                SyncRpcResponse(200, "\"accepted\"")
            }
            assertEquals(10L, sync.synchronize().revision)
            val repo = db.repo()
            assertTrue(repo.setCardDescription(CardId("one"), "0"))
            val original = db.syncQueueDao().forWorkspace(AccountA, WorkspaceA).single()
            db.syncDownloadDao().write {
                for (i in 1..500) {
                    val id = java.util.UUID.randomUUID().toString()
                    db.syncQueueDao().enqueue(original.copy(
                        sequence = 0, operationId = id,
                        payload = original.payload.replace(original.operationId, id).replace("\"0\"", "\"$i\""),
                    ))
                }
            }
            assertEquals(SyncReport(accepted = 500, pending = 1, revision = 10, limitReached = true), sync.synchronize())
            assertEquals(500, sent)
            assertEquals(SyncReport(accepted = 1, revision = 10), sync.synchronize())
            assertEquals(501, sent)
        } finally {
            db.close()
        }
    }

    @Test
    fun unavailableProfilesAndUnknownResponsesNeverConfirmPackets() = runTest {
        val db = inMemoryDatabase()
        try {
            val offline = OperationTransport { _, _, _ -> error("unexpected upload") }
            fun client(profile: DatabaseProfile) = ProfileSyncCoordinator(
                profile, db, FixedClock(), db.downloader(server, profile), AccountSyncAccess { null }, offline,
            )
            assertEquals(BoardDownloadResult.Failure.ProfileUnavailable, client(DatabaseProfile.Local).synchronize().failure)
            assertEquals(BoardDownloadResult.Failure.NeedsAuthentication, client(cloud).synchronize().failure)
            assertFalse(server.snapshotWasRead)
            assertEquals(10L, db.sync(sender = offline).synchronize().revision)
            assertTrue(db.repo().setCardDescription(CardId("one"), "keep"))
            for ((response, failure) in listOf(
                SyncRpcResponse(401, "{}") to BoardDownloadResult.Failure.NeedsAuthentication,
                SyncRpcResponse(503, "{}") to BoardDownloadResult.Failure.RetryLater,
                SyncRpcResponse(200, "{}") to BoardDownloadResult.Failure.InvalidResponse,
            )) {
                val sync = db.sync { _, _, _ -> response }
                assertEquals(SyncReport(pending = 1, revision = 10, failure = failure), sync.synchronize())
            }
            val missing = db.sync { _, _, _ -> SyncRpcResponse(404, """{"code":"P0002"}""") }
            assertEquals(SyncReport(pending = 1, revision = 10, deferred = 1), missing.synchronize())
            val oversized = db.sync { _, _, _ -> SyncRpcResponse(500, """{"code":"54000"}""") }
            assertEquals("payload_too_large", oversized.synchronize().firstRejections.single().code)
        } finally {
            db.close()
        }
    }
}
