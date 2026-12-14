package app.assister.data.board

import app.assister.domain.api.model.ConflictAction
import app.assister.core.auth.AccountSyncAccess
import app.assister.core.auth.LocalOnlyAccountController
import app.assister.domain.api.model.SyncOutcome
import kotlinx.coroutines.flow.first
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ChecklistItemId
import kotlin.time.Instant
import kotlinx.datetime.*
import app.assister.domain.impl.week.WeekClosing
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Files
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

/** Runs against the isolated PostgreSQL/TLS fixture, with two clients for A and one for B. */
class RevisionDownloadLiveTest {
    @Test
    fun loadsProfilesThroughHttpsAndRecoversAfterJournalTruncation() = runBlocking {
        val url = System.getenv("ASSISTER_Y04_TEST_URL")
        assumeTrue("Set ASSISTER_Y04_TEST_URL to run the isolated PostgreSQL/TLS integration test", url != null)
        val base = requireNotNull(url)
        val transport = HttpsRevisionPageTransport(base, "fixture-public-key")
        val cloudA = DatabaseProfile.Cloud(AccountA, WorkspaceA)
        val cloudB = DatabaseProfile.Cloud(AccountB, WorkspaceB)
        fun AssisterDatabase.client(profile: DatabaseProfile.Cloud, token: String) = ProfileRevisionDownload(
            profile, this, FixedClock(), downloadDispatchers(), AccountSyncAccess { token },
            RevisionPageClient(transport), SnapshotPageClient(transport),
        )

        val first = inMemoryDatabase()
        val second = inMemoryDatabase()
        val foreign = inMemoryDatabase()
        val wrongToken = inMemoryDatabase()
        try {
            val a1 = first.client(cloudA, "fixture-token-a")
            val a2 = second.client(cloudA, "fixture-token-a")
            val b = foreign.client(cloudB, "fixture-token-b")
            assertEquals(BoardDownloadResult.Failure.NeedsAuthentication, wrongToken.client(cloudA, "fixture-token-b").download())
            val baseA = assertIs<BoardDownloadResult.UpToDate>(a1.download()).revision
            assertEquals(BoardDownloadResult.UpToDate(baseA), a2.download())
            assertIs<BoardDownloadResult.UpToDate>(b.download())
            assertEquals(205, first.syncDownloadDao().cardsInColumn("custom").size)
            assertEquals(205, second.syncDownloadDao().cardsInColumn("custom").size)
            assertEquals("B only", foreign.syncDownloadDao().card("b-only")?.title)
            assertEquals(null, foreign.syncDownloadDao().card("card-001"))
            assertEquals(null, first.syncDownloadDao().card("b-only"))

            val local = first.repo(cloudA)
            assertTrue(local.setCardDescription(CardId("card-001"), "Неотправленный текст"))
            fixtureAction(base, "delete-column")
            assertEquals(BoardDownloadResult.UpToDate(baseA + 206), a1.download())
            assertEquals(BoardDownloadResult.UpToDate(baseA + 206), a2.download())
            assertEquals(205, first.syncDownloadDao().cardsInColumn("later").size)
            assertEquals(205, second.syncDownloadDao().cardsInColumn("later").size)
            assertEquals("Неотправленный текст", first.syncDownloadDao().card("card-001")?.description)

            val old = CardId("card-001")
            assertTrue(local.setCardTitle(old, "Новое название"))
            assertTrue(local.addCardComment(old, "Комментарий"))
            assertTrue(local.addChecklistItem(old, "Пункт"))
            val child = first.checklistDao().observeItems(old.value).first().single()
            assertTrue(local.renameChecklistItem(ChecklistItemId(child.id), "Правка пункта"))
            fixtureAction(base, "delete-card-and-prune")
            assertEquals(BoardDownloadResult.UpToDate(baseA + 207), a1.download())
            assertEquals(BoardDownloadResult.UpToDate(baseA + 207), a2.download())
            assertNotNull(first.syncDownloadDao().card("card-001")?.deletedAt)
            assertNotNull(second.syncDownloadDao().card("card-001")?.deletedAt)
            assertEquals(204, first.syncDownloadDao().cardsInColumn("later").size)
            assertEquals(204, second.syncDownloadDao().cardsInColumn("later").size)
            assertTrue(first.syncQueueDao().forWorkspace(AccountA, WorkspaceA).first().payload.contains("Неотправленный текст"))
            assertTrue(local.search("Неотправленный").isEmpty())
            assertEquals("B only", foreign.syncDownloadDao().card("b-only")?.title)

            // Lose the HTTP result after the transaction, then repeat against the same receipt.
            val access = AccountSyncAccess { "fixture-token-a" }
            val lost = OperationTransport { rpc, body, token ->
                assertEquals(200, transport.postRpc(rpc, body, token).status)
                error("response lost")
            }
            fun sync(sender: OperationTransport) =
                ProfileSyncCoordinator(cloudA, second, FixedClock(), a2, access, sender)
            val deleted = ProfileSyncCoordinator(cloudA, first, FixedClock(), a1, access, transport)
            val conflicts = RoomSyncRepository(first, cloudA, LocalOnlyAccountController, deleted, FixedClock(), downloadDispatchers())
            val refusals = deleted.synchronize().firstRejections
            assertEquals(5, refusals.size)
            val refusedEdit = refusals.first()
            assertEquals("card_deleted", refusedEdit.code)
            assertTrue(deleted.retry(refusedEdit.operationId).retryUnavailable)
            val changes = conflicts.changes().first()
            assertEquals(listOf("Неотправленный текст", "Новое название", "Комментарий", "Пункт", "Правка пункта"),
                changes.map { it.conflict?.proposed })
            val saved = changes.first().conflict!!
            assertEquals("Неотправленный текст", saved.proposed)
            conflicts.resolve(refusedEdit.operationId, ConflictAction.Close)
            assertTrue(conflicts.changes().first().first().conflict!!.seen)
            assertTrue(second.repo().setCardDescription(CardId("card-002"), "Y05"))
            assertEquals(BoardDownloadResult.Failure.RetryLater, sync(lost).synchronize().failure)
            assertEquals("pending", second.syncQueueDao().forWorkspace(AccountA, WorkspaceA).single().state)
            val report = sync(transport).synchronize()
            assertEquals(SyncReport(accepted = 1, revision = baseA + 208), report)
            assertEquals(BoardDownloadResult.UpToDate(baseA + 208), a1.download())
            assertEquals("Y05", first.syncDownloadDao().card("card-002")?.description)
            assertEquals(null, foreign.syncDownloadDao().card("card-002"))
            assertTrue(second.repo().setCardDescription(CardId("card-003"), "x".repeat(10001)))
            assertTrue(second.repo().setCardDescription(CardId("card-004"), "independent"))
            val rejected = sync(transport).synchronize()
            assertEquals("invalid_operation", rejected.firstRejections.single().code)
            assertEquals(SyncReport(accepted = 1, rejected = 1, revision = baseA + 209), rejected.copy(firstRejections = emptyList()))
            assertEquals(BoardDownloadResult.UpToDate(baseA + 209), a1.download())
            assertEquals("independent", first.syncDownloadDao().card("card-004")?.description)

            val diagnostics = RoomSyncRepository(second, cloudA, LocalOnlyAccountController,
                sync(transport), FixedClock(), downloadDispatchers())
            val refused = diagnostics.changes().first().single()
            assertEquals("invalid_operation", refused.rejection)
            diagnostics.retry(refused.id)
            assertEquals(refused, diagnostics.changes().first().single())
            assertEquals(SyncOutcome.Rejected, diagnostics.history().first().single().outcome)
            assertEquals(baseA + 209, diagnostics.status().first().revision)

            // Independent, offline clients with reversed wall clocks. Both upload orders.
            for (reverse in listOf(false, true)) {
                val left = inMemoryDatabase()
                val right = inMemoryDatabase()
                val fresh = inMemoryDatabase()
                try {
                    val l = left.client(cloudA, "fixture-token-a")
                    val r = right.client(cloudA, "fixture-token-a")
                    assertIs<BoardDownloadResult.UpToDate>(l.download())
                    assertIs<BoardDownloadResult.UpToDate>(r.download())
                    val fast = FixedClock(Instant.parse("2030-01-01T00:00:00Z"))
                    val x = RoomBoardRepository(left.boardDao(), fast, left.checklistDao(), left.labelDao(),
                        left.cardLinkDao(), left.commentDao(), cloudA)
                    val current = RoomBoardRepository(left.boardDao(), kotlin.time.Clock.System, left.checklistDao(),
                        left.labelDao(), left.cardLinkDao(), left.commentDao(), cloudA)
                    val y = right.repo()
                    val sendX = ProfileSyncCoordinator(cloudA, left, fast, l, access, transport)
                    val sendY = ProfileSyncCoordinator(cloudA, right, FixedClock(), r, access, transport)
                    suspend fun exchange() {
                        val order = if (reverse) listOf(sendY, sendX) else listOf(sendX, sendY)
                        for (sender in order) {
                            val result = sender.synchronize()
                            assertTrue(result.failure == null && result.pending == 0 && result.rejected == 0, result.toString())
                        }
                        assertIs<BoardDownloadResult.UpToDate>(l.download())
                        assertIs<BoardDownloadResult.UpToDate>(r.download())
                    }
                    val id = CardId(if (reverse) "card-011" else "card-010")
                    val other = CardId(if (reverse) "card-013" else "card-012")
                    assertTrue(x.addChecklistItem(id, "one"))
                    assertTrue(x.addChecklistItem(id, "two"))
                    exchange()
                    val items = left.checklistDao().observeItems(id.value).first()
                    val one = ChecklistItemId(items.first().id)
                    val two = ChecklistItemId(items.last().id)
                    assertTrue(x.renameChecklistItem(one, "left"))
                    assertTrue(y.renameChecklistItem(two, "right"))
                    assertTrue(y.setChecklistItemDone(one, true))
                    assertTrue(x.addCardComment(id, "A"))
                    assertTrue(y.addCardComment(id, "B"))
                    assertNotNull(current.moveCardWithUndo(id, ColumnId("current"), null, false))
                    assertTrue(x.setCardTitle(id, "renamed"))
                    assertTrue(y.setCardDescription(id, "offline"))
                    assertNotNull(x.setCardDoneWithUndo(other, true))
                    assertTrue(y.setCardDeadline(other, LocalDate.parse("2027-01-01")))
                    exchange()
                    val merged = requireNotNull(left.syncDownloadDao().card(id.value))
                    assertEquals(merged, right.syncDownloadDao().card(id.value))
                    assertEquals("current", merged.columnId)
                    assertEquals("offline", merged.description)
                    assertEquals("renamed", merged.title)
                    val done = requireNotNull(right.syncDownloadDao().card(other.value))
                    assertEquals(done, left.syncDownloadDao().card(other.value))
                    assertTrue(done.isDone)
                    assertEquals("2027-01-01", done.deadline)
                    assertTrue(x.setCardDescription(id, "A"))
                    assertTrue(y.setCardDescription(id, "B"))
                    assertTrue(x.renameChecklistItem(one, "A"))
                    assertTrue(y.renameChecklistItem(one, "B"))
                    assertNotNull(current.moveCardWithUndo(id, ColumnId("next"), null, false))
                    assertNotNull(y.moveCardWithUndo(id, ColumnId("later"), null, false))
                    exchange()
                    assertIs<BoardDownloadResult.UpToDate>(fresh.client(cloudA, "fixture-token-a").download())
                    val winner = if (reverse) "A" else "B"
                    val expected = left.syncDownloadDao().card(id.value)
                    for (db in listOf(left, right, fresh)) {
                        val card = requireNotNull(db.syncDownloadDao().card(id.value))
                        assertEquals(expected, card)
                        assertEquals(winner, card.description)
                        assertEquals(if (reverse) "next" else "later", card.columnId)
                        val list = db.checklistDao().observeItems(id.value).first()
                        assertEquals(listOf(winner, "right"), list.map { it.title })
                        assertTrue(list.first().isDone)
                        val comments = db.commentDao().observeProjectComments("project").first()
                        assertEquals(listOf("A", "B"), comments.filter { it.cardId == id.value }.map { it.text }.sorted())
                        val ops = db.boardDao().operationsFor(id.value)
                        val history = CardHistory.build(ops, emptyMap(), mapOf(id.value to card.createdAt)).getValue(id.value)
                        val descriptions = history.mapNotNull { it.change }.filter { it.field == "description" }
                        assertEquals(listOf("offline", if (reverse) "B" else "A", winner), descriptions.map { it.current })
                        assertEquals(descriptions[1].current, descriptions.last().previous)
                        val moves = history.mapNotNull { it.change }.filter { it.field == "column_id" }
                        assertEquals(listOf("later", "current", if (reverse) "later" else "next", card.columnId), moves.map { it.current })
                        assertEquals(history.size, history.distinctBy { it.id }.size)
                    }
                } finally {
                    left.close()
                    right.close()
                    fresh.close()
                }
            }
            repeat(2) { conflicts.resolve(refusedEdit.operationId, ConflictAction.Create) }
            val replacement = first.syncQueueDao().conflicts(AccountA, WorkspaceA).first().single { it.createdId != null }.createdId!!
            assertTrue(replacement != "card-001")
            assertEquals(2, deleted.synchronize().accepted)
            assertIs<BoardDownloadResult.UpToDate>(a2.download())
            assertNotNull(second.syncDownloadDao().card("card-001")?.deletedAt)
            assertEquals("Неотправленный текст", second.syncDownloadDao().card(replacement)?.description)

            suspend fun verifyClosedWeek() {
                val past = RoomBoardRepository(first.boardDao(), FixedClock(Instant.parse("2020-01-12T21:00:00Z")),
                    first.checklistDao(), first.labelDao(), first.cardLinkDao(), first.commentDao(), cloudA)
                val weeks = RoomSyncRepository(first, cloudA, LocalOnlyAccountController, deleted, kotlin.time.Clock.System, downloadDispatchers())
                val late = CardId("card-101")
                val cancel = CardId("card-102")
                assertNotNull(past.moveCardWithUndo(late, ColumnId("current"), null, false))
                assertNotNull(past.moveCardWithUndo(cancel, ColumnId("next"), null, false))
                assertTrue(past.setCardDescription(late, "independent"))
                val inbox = requireNotNull(past.addInboxCard("Inbox", app.assister.domain.api.model.CardSource.Manual))
                assertEquals(2, deleted.synchronize().accepted)
                assertNotNull(past.moveInboxCard(inbox, app.assister.domain.api.model.ProjectId("project"), ColumnId("current"),
                    app.assister.domain.api.model.InboxDeadlineChange.Set(LocalDate.parse("2031-01-02"), null)))
                assertEquals(null, deleted.synchronize().failure)
                val lateMoves = weeks.changes().first().filter { it.week != null }
                assertEquals(listOf("2020-01-13", "2020-01-20", "2020-01-13"), lateMoves.map { it.week?.target })
                assertEquals("later", first.syncDownloadDao().card(cancel.value)?.columnId)
                assertEquals(null, first.syncDownloadDao().card(inbox.value)?.columnId)
                // A stale dialog cannot silently approve a different week.
                val future = RoomSyncRepository(first, cloudA, LocalOnlyAccountController, deleted,
                    FixedClock(Instant.parse("2099-01-05T12:00:00Z")), downloadDispatchers())
                val previous = requireNotNull(lateMoves[1].week).suggested
                assertEquals(app.assister.domain.api.model.ConflictResult.WeekChanged,
                    future.resolve(lateMoves[1].id, ConflictAction.Move(previous)))
                assertTrue(weeks.changes().first().first { it.id == lateMoves[1].id }.week?.suggested != previous)
                weeks.resolve(lateMoves[1].id, ConflictAction.CancelMove)
                weeks.resolve(lateMoves.first().id, ConflictAction.Close)
                assertEquals(true, weeks.changes().first().first { it.id == lateMoves.first().id }.week?.seen)
                for (change in listOf(lateMoves.first(), lateMoves.last())) {
                    repeat(2) { weeks.resolve(change.id, ConflictAction.Move(requireNotNull(change.week).suggested)) }
                }
                assertEquals(2, deleted.synchronize().accepted)
                assertIs<BoardDownloadResult.UpToDate>(a2.download())
                assertEquals("later", second.syncDownloadDao().card(cancel.value)?.columnId)
                assertEquals("current", second.syncDownloadDao().card(inbox.value)?.columnId)
                assertEquals("2031-01-02", second.syncDownloadDao().card(inbox.value)?.deadline)
                val moved = requireNotNull(second.syncDownloadDao().card(late.value))
                assertEquals("current", moved.columnId)
                assertEquals("independent", moved.description)
                val history = CardHistory.build(first.boardDao().observeProjectCardHistory("project").first(),
                    emptyMap(), mapOf(late.value to moved.createdAt)).getValue(late.value)
                assertEquals(1, history.count { it.change?.field == "column_id" && it.change?.current == "current" })
                assertTrue(history.none { it.kind == app.assister.domain.api.model.CardHistoryKind.Moved })
            }
            verifyClosedWeek()

            fun openClient(directory: java.nio.file.Path) =
                Room.databaseBuilder<AssisterDatabase>(name = directory.resolve("client.db").toString())
                    .setDriver(BundledSQLiteDriver()).build()

            // T06 S4/S5: fail before delivery, reject only the invalid branch, reopen the file.
            suspend fun verifyQueueRecovery() {
                val directory = Files.createTempDirectory("t06-room")
                var disk = openClient(directory)
                try {
                    fun coordinator(sender: OperationTransport) = ProfileSyncCoordinator(
                        cloudA, disk, FixedClock(), disk.client(cloudA, "fixture-token-a"), access, sender,
                    )
                    val initial = assertNotNull(coordinator(transport).synchronize().revision)
                    val repo = disk.repo()
                    val invalid = "x".repeat(10001)
                    repo.addCard(ColumnId("later"), invalid)
                    suspend fun id(title: String) = CardId(disk.syncDownloadDao().cardsInColumn("later").single { it.title == title }.id)
                    val bad = id(invalid)
                    assertTrue(repo.setCardDescription(bad, "blocked"))
                    repo.addCard(ColumnId("later"), "T06 independent")
                    val good = id("T06 independent")
                    assertTrue(repo.setCardDescription(CardId("card-099"), "T06 C"))
                    suspend fun packets() = disk.syncQueueDao().forWorkspace(AccountA, WorkspaceA)
                    val before = packets().map { it.operationId }
                    assertEquals(4, before.size)
                    val offline = coordinator(OperationTransport { _, _, _ -> error("offline before request") }).synchronize()
                    assertEquals(BoardDownloadResult.Failure.RetryLater, offline.failure)
                    assertEquals(4, offline.pending)
                    assertEquals(before, packets().map { it.operationId })
                    val sent = coordinator(transport).synchronize()
                    assertEquals("invalid_operation", sent.firstRejections.single().code)
                    assertEquals(SyncReport(accepted = 2, rejected = 1, deferred = 1, pending = 1, revision = initial + 2),
                        sent.copy(firstRejections = emptyList()))
                    disk.close()
                    disk = openClient(directory)
                    assertEquals(before, packets().map { it.operationId })
                    assertEquals(listOf("rejected", "pending", "accepted", "accepted"), packets().map { it.state })
                    assertEquals("invalid_operation", packets().first().failureCode)
                    assertEquals(sent.copy(accepted = 0), coordinator(transport).synchronize())
                    assertEquals(BoardDownloadResult.UpToDate(initial + 2), a1.download())
                    assertEquals(null, first.syncDownloadDao().card(bad.value))
                    assertEquals("T06 independent", first.syncDownloadDao().card(good.value)?.title)
                    assertEquals("T06 C", first.syncDownloadDao().card("card-099")?.description)
                    assertTrue(disk.repo().setCardDescription(good, "T06 edit"))
                    assertEquals(1, coordinator(transport).synchronize().accepted)
                    val disconnected = ProfileRevisionDownload(
                        cloudA, second, FixedClock(), downloadDispatchers(), access,
                        RevisionPageClient(RevisionPageTransport { _, _ -> error("disconnected") }), SnapshotPageClient(transport),
                    )
                    assertEquals(BoardDownloadResult.Failure.RetryLater, disconnected.download())
                    assertEquals(initial, RoomRevisionDownload(second, FixedClock()).cursor(DownloadProfile(AccountA, WorkspaceA)))
                    assertEquals(null, second.syncDownloadDao().card(good.value))
                    repeat(2) { assertEquals(BoardDownloadResult.UpToDate(initial + 3), a2.download()) }
                    assertEquals("T06 edit", second.syncDownloadDao().card(good.value)?.description)
                    assertIs<BoardDownloadResult.UpToDate>(b.download())
                    assertEquals(null, foreign.syncDownloadDao().card(good.value))
                } finally {
                    disk.close()
                    directory.toFile().deleteRecursively()
                }
            }
            verifyQueueRecovery()

            suspend fun verifyOfflineClosing() {
                val zone = TimeZone.of("Europe/Minsk")
                val today = kotlin.time.Clock.System.now().toLocalDateTime(zone).date
                val monday = today.minus(DatePeriod(days = today.dayOfWeek.isoDayNumber - 1))
                val week = monday.minus(DatePeriod(days = 7))
                val device = monday.atStartOfDayIn(zone) - kotlin.time.Duration.parse("1h")
                val offline = RoomBoardRepository(first.boardDao(), FixedClock(device), first.checklistDao(),
                    first.labelDao(), first.cardLinkDao(), first.commentDao(), cloudA)
                val count = System.getenv("ASSISTER_T06_WEEKS")?.toInt() ?: 1
                val periods = (count downTo 1).map { monday.minus(DatePeriod(days = it * 7)) }
                val lateId = CardId("card-101")
                val carried = first.syncDownloadDao().cardsInColumn("current").single { it.title == "Inbox" }
                for (period in periods.dropLast(1)) {
                    repeat(2) { offline.closeWeek(period, WeekClosing::close) }
                    assertEquals(false, first.boardDao().closedWeek(period.toString())?.confirmed)
                }
                assertNotNull(offline.setCardDoneWithUndo(lateId, true))
                for (client in listOf(first, second)) {
                    val repo = RoomBoardRepository(client.boardDao(), FixedClock(monday.atStartOfDayIn(zone)),
                        client.checklistDao(), client.labelDao(), client.cardLinkDao(), client.commentDao(), cloudA)
                    repeat(2) { repo.closeWeek(week, WeekClosing::close) }
                    assertEquals(false, client.boardDao().closedWeek(week.toString())?.confirmed)
                }
                assertEquals(week.toString(), first.syncDownloadDao().card(lateId.value)?.archivedWeekStart)
                assertEquals(1, second.syncDownloadDao().card(lateId.value)?.carryCount)
                assertEquals(1, first.syncQueueDao().countState(AccountA, WorkspaceA, "pending"))
                fixtureAction(base, "week-boundary")
                val closed = assertIs<BoardDownloadResult.UpToDate>(a2.download())
                val after = monday.atStartOfDayIn(zone) + kotlin.time.Duration.parse("1h")
                val afterRepo = RoomBoardRepository(first.boardDao(), FixedClock(after), first.checklistDao(),
                    first.labelDao(), first.cardLinkDao(), first.commentDao(), cloudA)
                assertEquals(count, first.syncDownloadDao().card(carried.id)?.carryCount)
                assertNotNull(afterRepo.setCardDoneWithUndo(CardId(carried.id), true))
                assertEquals(closed, a1.download())
                val interrupted = ProfileSyncCoordinator(cloudA, first, FixedClock(), a1, access, lost)
                assertEquals(BoardDownloadResult.Failure.RetryLater, interrupted.synchronize().failure)
                assertEquals(2, first.syncQueueDao().countState(AccountA, WorkspaceA, "pending"))
                assertEquals(2, deleted.synchronize().accepted)
                assertEquals(0, deleted.synchronize().accepted)
                assertIs<BoardDownloadResult.UpToDate>(a2.download())
                val directory = Files.createTempDirectory("t06-week")
                var snapshot = openClient(directory)
                try {
                    val revision = assertIs<BoardDownloadResult.UpToDate>(snapshot.client(cloudA, "fixture-token-a").download())
                    snapshot.close()
                    snapshot = openClient(directory)
                    assertEquals(revision, snapshot.client(cloudA, "fixture-token-a").download())
                    for (client in listOf(first, second, snapshot)) {
                        val summary = assertNotNull(client.boardDao().closedWeek(week.toString()))
                        assertTrue(summary.confirmed)
                        assertEquals(first.boardDao().closedWeekProjects(week.toString()), client.boardDao().closedWeekProjects(week.toString()))
                        assertEquals(first.boardDao().observeSummaryCarriedCards(week.toString()).first(),
                            client.boardDao().observeSummaryCarriedCards(week.toString()).first())
                        assertEquals(first.boardDao().closedWeek(week.toString()), summary)
                        val card = assertNotNull(client.syncDownloadDao().card(lateId.value))
                        assertEquals(first.syncDownloadDao().card(lateId.value), card)
                        assertEquals(count, card.carryCount)
                        assertTrue(card.isDone && card.archivedWeekStart == null)
                        val history = CardHistory.build(client.boardDao().observeProjectCardHistory("project").first(),
                            emptyMap(), mapOf(card.id to card.createdAt)).getValue(card.id)
                        assertEquals((1..count).toList(), history.filter {
                            it.kind == app.assister.domain.api.model.CardHistoryKind.Carried
                        }.map { requireNotNull(it.carryCount) }.sorted())
                        val done = assertNotNull(client.syncDownloadDao().card(carried.id))
                        assertEquals(first.syncDownloadDao().card(carried.id), done)
                        assertTrue(done.isDone && done.columnId == "current")
                        assertEquals(count, done.carryCount)
                        assertEquals(after.toEpochMilliseconds(), done.doneAt)
                        for (period in periods) {
                            val key = period.toString()
                            assertEquals(true, client.boardDao().closedWeek(key)?.confirmed)
                            assertEquals(first.boardDao().closedWeek(key), client.boardDao().closedWeek(key))
                        }
                        assertTrue(history.none { it.kind == app.assister.domain.api.model.CardHistoryKind.Archived })
                        val status = history.single { it.change?.field == "is_done" && it.change?.current == "true" }
                        assertEquals(device, status.at)
                        assertEquals(monday, status.weekStart)
                    }
                } finally {
                    snapshot.close()
                    directory.toFile().deleteRecursively()
                }
                for (client in listOf(first, second)) {
                    val dao = client.syncDownloadDao()
                    assertEquals(count, dao.card("y11-current")?.carryCount)
                    assertEquals("current", dao.card("y11-next")?.columnId)
                    assertEquals(count - 1, dao.card("y11-next")?.carryCount)
                    assertNotNull(dao.card("y11-later")?.archivedWeekStart)
                }
            }
            verifyOfflineClosing()
            verifyImportThroughHttps(transport, second, a2)
        } finally {
            first.close()
            second.close()
            foreign.close()
            wrongToken.close()
        }
    }

    private fun fixtureAction(base: String, action: String) {
        val connection = URI(base + "/fixture/" + action).toURL().openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 5_000
            connection.readTimeout = 10_000
            assertEquals(204, connection.responseCode)
        } finally {
            connection.disconnect()
        }
    }
}
