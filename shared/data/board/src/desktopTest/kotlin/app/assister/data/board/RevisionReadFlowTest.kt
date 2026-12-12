package app.assister.data.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** An in-memory test server exercises paging, not the live Supabase service. */
class RevisionReadFlowTest {
    @Test fun splitGroupSurvivesLostResponseAndRestartFromCommittedCursor() = runTest {
        var failNext = false
        val requests = mutableListOf<Long>()
        val transport = RevisionPageTransport { body, _ ->
            val request = Json.parseToJsonElement(body).jsonObject
            val after = request.getValue("p_after").jsonPrimitive.long
            val limit = request.getValue("p_limit").jsonPrimitive.int
            requests.add(after)
            if (failNext) {
                failNext = false
                throw IllegalStateException("simulated lost response")
            }
            val rows = buildJsonArray {
                for (revision in ((after + 1)..minOf(205L, after + limit))) {
                    add(buildJsonObject {
                        put("revision", revision)
                        put("workspace_id", "workspace-a")
                        put("operation_id", "operation-a")
                        put("event_index", (revision - 1).toInt())
                        put("event_count", 205)
                        put("entity_type", "card")
                        put("entity_id", "card-$revision")
                        put("action", "upsert")
                        put("data", buildJsonObject { put("title", "task-$revision") })
                    })
                }
            }
            SyncRpcResponse(200, rows.toString())
        }
        val client = RevisionPageClient(transport)
        val credentials = SyncCredentials("account-a", "test-token")
        var durableCursor = 0L
        val assembler = RevisionGroupAssembler(durableCursor)
        val first = assertIs<RevisionReadResult.Page>(client.read("account-a", credentials, 0, 200, assembler))
        assertEquals(0, first.result.completeCursor)
        assertEquals(200, first.result.readCursor)
        failNext = true
        assertEquals(RevisionReadResult.RetryLater, client.read("account-a", credentials, 200, 200, assembler))
        assertEquals(200, assembler.nextReadCursor)
        val last = assertIs<RevisionReadResult.Page>(client.read("account-a", credentials, 200, 200, assembler))
        assertEquals(205, last.result.completeGroups.single().size)
        assertEquals(listOf(0L, 200L, 200L), requests)
        assertEquals(RevisionReadResult.AwaitingCommit, client.read("account-a", credentials, 205, 200, assembler))
        // Failed local transaction: the cursor did not move, and the complete group remains available.
        assertEquals(0, durableCursor)
        assertEquals(last.result, assembler.pendingCommit())
        // Simulate process restart before commit: all pages are fetched again from the durable cursor.
        val restarted = RevisionGroupAssembler(durableCursor)
        assertIs<RevisionReadResult.Page>(client.read("account-a", credentials, 0, 200, restarted))
        val replay = assertIs<RevisionReadResult.Page>(client.read("account-a", credentials, 200, 200, restarted))
        assertEquals(last.result.completeGroups, replay.result.completeGroups)
        // A real Y04 database transaction must atomically apply the group and persist its cursor.
        durableCursor = replay.result.completeCursor
        assertEquals(true, restarted.acknowledgeCommitted(durableCursor))
        val next = assertIs<RevisionReadResult.Page>(client.read("account-a", credentials, durableCursor, 200, restarted))
        assertEquals(205, next.result.completeCursor)
        assertEquals(emptyList(), next.result.completeGroups)
    }
}
