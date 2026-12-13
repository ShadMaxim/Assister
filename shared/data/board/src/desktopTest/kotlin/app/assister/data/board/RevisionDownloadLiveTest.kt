package app.assister.data.board

import app.assister.core.auth.AccountSyncAccess
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.DatabaseProfile
import app.assister.domain.api.model.CardId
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

            fixtureAction(base, "delete-card-and-prune")
            assertEquals(BoardDownloadResult.UpToDate(baseA + 207), a1.download())
            assertEquals(BoardDownloadResult.UpToDate(baseA + 207), a2.download())
            assertNotNull(first.syncDownloadDao().card("card-001")?.deletedAt)
            assertNotNull(second.syncDownloadDao().card("card-001")?.deletedAt)
            assertEquals(204, first.syncDownloadDao().cardsInColumn("later").size)
            assertEquals(204, second.syncDownloadDao().cardsInColumn("later").size)
            assertTrue(first.syncQueueDao().forWorkspace(AccountA, WorkspaceA).single().payload.contains("Неотправленный текст"))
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
