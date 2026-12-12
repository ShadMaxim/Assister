package app.assister.data.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int

class RevisionPageClientTest {
    private fun row(rev: Int, index: Int) = """{"revision":$rev,"workspace_id":"w","operation_id":"o","event_index":$index,"event_count":2,"entity_type":"card","entity_id":"c$rev","action":"upsert","data":{}}"""

    @Test fun lostResponseAndInvalidPageLeaveBufferedGroupUnchanged() = runTest {
        var response = SyncRpcResponse(200, "[${row(1, 0)}]")
        val client = RevisionPageClient(RevisionPageTransport { _, _ -> response })
        val assembler = RevisionGroupAssembler(0)
        val credentials = SyncCredentials("account", "token")
        val first = assertIs<RevisionReadResult.Page>(client.read("account", credentials, 0, 1, assembler))
        assertEquals(0, first.result.completeCursor)
        response = SyncRpcResponse(503, "")
        assertEquals(RevisionReadResult.RetryLater, client.read("account", credentials, 1, 1, assembler))
        response = SyncRpcResponse(200, "[${row(3, 1)}]")
        assertEquals(RevisionReadResult.InvalidResponse, client.read("account", credentials, 1, 1, assembler))
        response = SyncRpcResponse(200, "[${row(2, 1)}]")
        val second = assertIs<RevisionReadResult.Page>(client.read("account", credentials, 1, 1, assembler))
        assertEquals(2, second.result.completeCursor)
        assertEquals(2, second.result.completeGroups.single().size)
    }

    @Test fun checksAccountAndResponseBeforeApplyingPage() = runTest {
        var calls = 0
        val client = RevisionPageClient(RevisionPageTransport { _, _ -> calls++; SyncRpcResponse(200, "not-json") })
        val assembler = RevisionGroupAssembler(0)
        assertEquals(RevisionReadResult.NeedsAuthentication, client.read("other", SyncCredentials("a", "token"), 0, 2, assembler))
        assertEquals(0, calls)
        assertEquals(RevisionReadResult.InvalidResponse, client.read("a", SyncCredentials("a", "token"), 0, 2, assembler))
        assertEquals(0, assembler.accept(emptyList()).completeCursor)
    }
    @Test fun transportRequiresSafeHttpsOrigin() {
        assertFailsWith<IllegalArgumentException> { HttpsRevisionPageTransport("http://example.com", "key") }
        assertFailsWith<IllegalArgumentException> { HttpsRevisionPageTransport("https://example.com/path", "key") }
        assertFailsWith<IllegalArgumentException> { HttpsRevisionPageTransport("https://user@example.com", "key") }
        HttpsRevisionPageTransport("https://example.com", "key")
    }

    @Test fun oversizedPageIsRetriedWithSameCursorAndSmallerLimit() = runTest {
        val limits = mutableListOf<Int>()
        val cursors = mutableListOf<String>()
        val client = RevisionPageClient(RevisionPageTransport { body, _ ->
            val request = Json.parseToJsonElement(body).jsonObject
            val limit = request.getValue("p_limit").jsonPrimitive.int
            limits.add(limit)
            cursors.add(request.getValue("p_after").jsonPrimitive.content)
            if (limit > 1) throw RevisionPageTooLarge()
            SyncRpcResponse(200, "[${row(1, 0)}]")
        })
        val assembler = RevisionGroupAssembler(0)
        val result = assertIs<RevisionReadResult.Page>(client.read("a", SyncCredentials("a", "token"), 0, 5, assembler))
        assertEquals(listOf(5, 2, 1), limits)
        assertEquals(listOf("0", "0", "0"), cursors)
        assertEquals(0, result.result.completeCursor)
        assertEquals(1, result.result.readCursor)
    }

    @Test fun singleOversizedEventLeavesCursorUnchanged() = runTest {
        var calls = 0
        val client = RevisionPageClient(RevisionPageTransport { _, _ -> calls++; throw RevisionPageTooLarge() })
        val assembler = RevisionGroupAssembler(0)
        assertEquals(RevisionReadResult.EventTooLarge, client.read("a", SyncCredentials("a", "token"), 0, 2, assembler))
        assertEquals(2, calls)
        assertEquals(0, assembler.nextReadCursor)
    }

    @Test fun assemblerCannotBeReusedAcrossAccounts() = runTest {
        var calls = 0
        val client = RevisionPageClient(RevisionPageTransport { _, _ -> calls++; SyncRpcResponse(200, "[${row(1, 0)}]") })
        val assembler = RevisionGroupAssembler(0)
        assertIs<RevisionReadResult.Page>(client.read("a", SyncCredentials("a", "token"), 0, 1, assembler))
        assertEquals(RevisionReadResult.NeedsAuthentication, client.read("b", SyncCredentials("b", "token"), 1, 1, assembler))
        assertEquals(1, calls)
        assertEquals(1, assembler.nextReadCursor)
    }

    @Test fun concurrentReadsDoNotReuseStaleCursor() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val client = RevisionPageClient(RevisionPageTransport { _, _ ->
            calls++
            entered.complete(Unit)
            release.await()
            SyncRpcResponse(200, "[${row(1, 0)}]")
        })
        val assembler = RevisionGroupAssembler(0)
        val credentials = SyncCredentials("a", "token")
        val first = async { client.read("a", credentials, 0, 1, assembler) }
        entered.await()
        val second = async { client.read("a", credentials, 0, 1, assembler) }
        runCurrent()
        assertEquals(1, calls)
        release.complete(Unit)
        assertIs<RevisionReadResult.Page>(first.await())
        assertEquals(RevisionReadResult.InvalidResponse, second.await())
        assertEquals(1, calls)
    }

    @Test fun clientWillNotFetchNextPageUntilCompleteBatchIsCommitted() = runTest {
        var calls = 0
        val single = row(1, 0).replace("\"event_count\":2", "\"event_count\":1")
        val client = RevisionPageClient(RevisionPageTransport { _, _ -> calls++; SyncRpcResponse(200, "[$single]") })
        val assembler = RevisionGroupAssembler(0)
        val credentials = SyncCredentials("a", "token")
        assertIs<RevisionReadResult.Page>(client.read("a", credentials, 0, 1, assembler))
        assertEquals(RevisionReadResult.AwaitingCommit, client.read("a", credentials, 1, 1, assembler))
        assertEquals(1, calls)
        assertEquals(1, assembler.pendingCommit()?.completeCursor)
        assertEquals(true, assembler.acknowledgeCommitted(1))
    }

    @Test fun oversizedGroupReturnsExplicitFailureWithoutAdvancing() = runTest {
        val client = RevisionPageClient(RevisionPageTransport { _, _ -> SyncRpcResponse(200, "[${row(1, 0)}]") })
        val assembler = RevisionGroupAssembler(0, maxGroupBytes = 1)
        assertEquals(RevisionReadResult.GroupTooLarge, client.read("a", SyncCredentials("a", "token"), 0, 1, assembler))
        assertEquals(0, assembler.nextReadCursor)
        assertEquals(null, assembler.pendingCommit())
    }


    @Test fun expiredCursorDoesNotAdvanceOrDiscardBufferedGroup() = runTest {
        var response = SyncRpcResponse(200, "[${row(1, 0)}]")
        val client = RevisionPageClient(RevisionPageTransport { _, _ -> response })
        val assembler = RevisionGroupAssembler(0)
        val credentials = SyncCredentials("account", "token")
        assertIs<RevisionReadResult.Page>(client.read("account", credentials, 0, 1, assembler))
        response = SyncRpcResponse(410, """{"code":"PT410","message":"revision_cursor_expired","details":null}""")
        assertEquals(RevisionReadResult.CursorExpired, client.read("account", credentials, 1, 1, assembler))
        assertEquals(1, assembler.nextReadCursor)
        assertEquals(null, assembler.pendingCommit())
        response = SyncRpcResponse(200, "[${row(2, 1)}]")
        val resumed = assertIs<RevisionReadResult.Page>(client.read("account", credentials, 1, 1, assembler))
        assertEquals(2, resumed.result.completeCursor)
        assertEquals(2, resumed.result.completeGroups.single().size)
    }

    @Test fun cursorAheadAndGapAreExplicitAndUnknownErrorsStayUnconfirmed() = runTest {
        var response = SyncRpcResponse(409, """{"code":"PT409","message":"revision_cursor_ahead"}""")
        val client = RevisionPageClient(RevisionPageTransport { _, _ -> response })
        val assembler = RevisionGroupAssembler(5)
        val credentials = SyncCredentials("account", "token")
        assertEquals(RevisionReadResult.CursorAhead, client.read("account", credentials, 5, 1, assembler))
        response = SyncRpcResponse(409, """{"code":"PT409","message":"revision_gap"}""")
        assertEquals(RevisionReadResult.RevisionGap, client.read("account", credentials, 5, 1, assembler))
        response = SyncRpcResponse(410, """{"code":"other","message":"revision_cursor_expired"}""")
        assertEquals(RevisionReadResult.InvalidResponse, client.read("account", credentials, 5, 1, assembler))
        response = SyncRpcResponse(410, "not-json")
        assertEquals(RevisionReadResult.InvalidResponse, client.read("account", credentials, 5, 1, assembler))
        assertEquals(5, assembler.nextReadCursor)
        assertEquals(null, assembler.pendingCommit())
    }
}
