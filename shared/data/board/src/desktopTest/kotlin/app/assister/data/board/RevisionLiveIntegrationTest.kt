package app.assister.data.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Assume.assumeTrue

/** Opt-in test: the launcher creates isolated server fixtures and supplies short-lived sessions. */
class RevisionLiveIntegrationTest {
    @Test fun readsPagesAndSeparatesRealSessions() = runTest {
        fun env(name: String) = System.getenv("ASSISTER_Y02_TEST_" + name)
        val url = env("URL")
        val key = env("KEY")
        val accountA = env("ACCOUNT_A")
        val tokenA = env("TOKEN_A")
        val accountB = env("ACCOUNT_B")
        val tokenB = env("TOKEN_B")
        val workspaceA = env("WORKSPACE_A")
        val workspaceB = env("WORKSPACE_B")
        val values = listOf(url, key, accountA, tokenA, accountB, tokenB, workspaceA, workspaceB)
        assumeTrue("Live test requires isolated fixtures and two temporary sessions", values.all { !it.isNullOrBlank() })
        val client = RevisionPageClient(HttpsRevisionPageTransport(url!!, key!!))
        val credentialsA = SyncCredentials(accountA!!, tokenA!!)
        val credentialsB = SyncCredentials(accountB!!, tokenB!!)
        val firstAttempt = RevisionGroupAssembler(0)
        val first = assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, 0, 1, firstAttempt))
        assertEquals(0, first.result.completeCursor)
        assertEquals(1, first.result.readCursor)

        // Restart before committing: the first page must be read identically again.
        val assemblerA = RevisionGroupAssembler(0)
        val retry = assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, 0, 1, assemblerA))
        assertEquals(first.result.readCursor, retry.result.readCursor)
        val group = assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, 1, 1, assemblerA))
        assertEquals(2, group.result.completeCursor)
        assertEquals(listOf("test-a-first", "test-a-second"), group.result.completeGroups.single().map { it.entityId })
        assertTrue(group.result.completeGroups.single().all { it.workspaceId == workspaceA })
        assertTrue(assemblerA.acknowledgeCommitted(2))
        val deletion = assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, 2, 1, assemblerA))
        assertEquals("delete", deletion.result.completeGroups.single().single().action)
        assertEquals("test-a-deleted", deletion.result.completeGroups.single().single().entityId)
        assertTrue(assemblerA.acknowledgeCommitted(3))
        assertTrue(assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, 3, 5, assemblerA)).result.completeGroups.isEmpty())

        val assemblerB = RevisionGroupAssembler(0)
        val other = assertIs<RevisionReadResult.Page>(client.read(accountB, credentialsB, 0, 5, assemblerB))
        val bEvent = other.result.completeGroups.single().single()
        assertEquals("test-b-only", bEvent.entityId)
        assertEquals(workspaceB, bEvent.workspaceId)
        assertTrue(assemblerB.acknowledgeCommitted(1))
        assertTrue(assertIs<RevisionReadResult.Page>(client.read(accountB, credentialsB, 1, 5, assemblerB)).result.completeGroups.isEmpty())
        assertEquals(RevisionReadResult.NeedsAuthentication, client.read(accountA, credentialsB, 0, 1, RevisionGroupAssembler(0)))

        // The local TLS fixture exercises PostgREST-shaped errors without real credentials.
        if (env("FAKE_CURSOR_ERRORS") == "1") {
            val cases = listOf(
                5L to RevisionReadResult.CursorExpired,
                6L to RevisionReadResult.CursorAhead,
                7L to RevisionReadResult.RevisionGap,
            )
            for ((cursor, expected) in cases) {
                val assembler = RevisionGroupAssembler(cursor)
                assertEquals(expected, client.read(accountA, credentialsA, cursor, 1, assembler))
                assertEquals(cursor, assembler.nextReadCursor)
            }
        }
    }
}
