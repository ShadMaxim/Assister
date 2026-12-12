package app.assister.data.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue

/**
 * Opt-in test against the deployed Y02 journal. `docs/y02-live-journal-test.py` signs in two test
 * accounts, records real operations through the Y01 handlers and passes the cursors and IDs here:
 * account A — project with three columns (one group of 4 events), card created, retitled and deleted;
 * account B — its own project.
 */
class RevisionJournalLiveTest {
    @Test
    fun readsDeployedJournalWithRealSessions() = runTest {
        fun env(name: String) = System.getenv("ASSISTER_Y02_JOURNAL_" + name)
        val names = listOf(
            "URL",
            "KEY",
            "ACCOUNT_A",
            "TOKEN_A",
            "WORKSPACE_A",
            "START_A",
            "PROJECT_A",
            "CARD_A",
            "TITLE_A",
            "ACCOUNT_B",
            "TOKEN_B",
            "WORKSPACE_B",
            "START_B",
            "PROJECT_B",
        )
        assumeTrue("Live test requires the journal launcher", names.all { !env(it).isNullOrBlank() })
        val client = RevisionPageClient(
            transport = HttpsRevisionPageTransport(
                projectUrl = env("URL"),
                publishableKey = env("KEY"),
            ),
        )
        val accountA = env("ACCOUNT_A")
        val accountB = env("ACCOUNT_B")
        val credentialsA = SyncCredentials(
            accountId = accountA,
            accessToken = env("TOKEN_A"),
        )
        val credentialsB = SyncCredentials(
            accountId = accountB,
            accessToken = env("TOKEN_B"),
        )
        val startA = env("START_A").toLong()
        val startB = env("START_B").toLong()

        // The project group (project + three system columns) is split over pages of one event.
        val first = assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, startA, 1, RevisionGroupAssembler(startA)))
        assertEquals(startA, first.result.completeCursor)
        assertEquals(startA + 1, first.result.readCursor)
        assertTrue(first.result.completeGroups.isEmpty())

        // Restart before committing: a new assembler reads the same page again from the saved cursor.
        val assemblerA = RevisionGroupAssembler(startA)
        var page = assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, startA, 1, assemblerA))
        assertEquals(first.result.readCursor, page.result.readCursor)
        repeat(3) {
            page = assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, assemblerA.nextReadCursor, 1, assemblerA))
        }
        assertEquals(startA + 4, page.result.completeCursor)
        val projectGroup = page.result.completeGroups.single()
        assertEquals(4, projectGroup.size)
        assertTrue(projectGroup.all { it.workspaceId == env("WORKSPACE_A") && it.action == "upsert" && it.eventCount == 4 })
        assertEquals(1, projectGroup.count { it.entityType == "project" && it.entityId == env("PROJECT_A") })
        assertEquals(3, projectGroup.count { it.entityType == "column" })
        assertEquals(1, projectGroup.map { it.operationId }.distinct().size)
        assertTrue(assemblerA.acknowledgeCommitted(startA + 4))

        // Card created, retitled and deleted: three single-event groups, the last one an explicit deletion.
        val cards = assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, startA + 4, 5, assemblerA))
        assertEquals(startA + 7, cards.result.completeCursor)
        val events = cards.result.completeGroups.map { it.single() }
        assertEquals(listOf("upsert", "upsert", "delete"), events.map { it.action })
        assertTrue(events.all { it.entityType == "card" && it.entityId == env("CARD_A") })
        assertEquals(env("TITLE_A"), events[1].data?.get("title")?.jsonPrimitive?.content)
        assertEquals(null, events[2].data)
        assertTrue(assemblerA.acknowledgeCommitted(startA + 7))
        val tailA = assertIs<RevisionReadResult.Page>(client.read(accountA, credentialsA, startA + 7, 5, assemblerA))
        assertTrue(tailA.result.completeGroups.isEmpty())

        // Account B sees only its own project group.
        val assemblerB = RevisionGroupAssembler(startB)
        val other = assertIs<RevisionReadResult.Page>(client.read(accountB, credentialsB, startB, 5, assemblerB))
        val groupB = other.result.completeGroups.single()
        assertEquals(4, groupB.size)
        assertTrue(groupB.all { it.workspaceId == env("WORKSPACE_B") })
        assertTrue(groupB.any { it.entityType == "project" && it.entityId == env("PROJECT_B") })
        assertTrue(groupB.none { it.entityId == env("PROJECT_A") || it.entityId == env("CARD_A") })
        assertTrue(assemblerB.acknowledgeCommitted(startB + 4))
        val tailB = assertIs<RevisionReadResult.Page>(client.read(accountB, credentialsB, startB + 4, 5, assemblerB))
        assertTrue(tailB.result.completeGroups.isEmpty())

        assertEquals(RevisionReadResult.NeedsAuthentication, client.read(accountA, credentialsB, startA, 1, RevisionGroupAssembler(startA)))
    }
}
