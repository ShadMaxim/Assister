package app.assister.data.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.json.buildJsonObject

class RevisionGroupAssemblerTest {
    private fun event(rev: Long, index: Int, count: Int, op: String = "one") =
        RevisionEvent(rev, "workspace", op, index, count, "card", "card-$rev", "upsert", buildJsonObject {})

    @Test fun splitGroupCommitsOnlyAfterItsFinalPage() {
        val assembler = RevisionGroupAssembler(10)
        val first = assembler.accept(listOf(event(11, 0, 3), event(12, 1, 3)))
        assertEquals(10, first.completeCursor)
        assertEquals(12, first.readCursor)
        assertEquals(emptyList(), first.completeGroups)
        val second = assembler.accept(listOf(event(13, 2, 3), event(14, 0, 1, "two")))
        assertEquals(14, second.completeCursor)
        assertEquals(listOf(3, 1), second.completeGroups.map { it.size })
        val restarted = RevisionGroupAssembler(10)
        assertEquals(13, restarted.accept(listOf(event(11, 0, 3), event(12, 1, 3), event(13, 2, 3))).completeCursor)
    }

    @Test fun invalidPageDoesNotChangeBufferedData() {
        val assembler = RevisionGroupAssembler(0)
        assembler.accept(listOf(event(1, 0, 2)))
        assertFailsWith<IllegalArgumentException> { assembler.accept(listOf(event(2, 1, 2, "other"))) }
        assertFailsWith<IllegalArgumentException> { assembler.accept(listOf(event(3, 1, 2))) }
        val result = assembler.accept(listOf(event(2, 1, 2)))
        assertEquals(2, result.completeCursor)
        assertEquals(listOf(1L, 2L), result.completeGroups.single().map { it.revision })
    }

    @Test fun rejectsIncompleteStartAndMalformedDeletes() {
        val assembler = RevisionGroupAssembler(0)
        assertFailsWith<IllegalArgumentException> { assembler.accept(listOf(event(1, 1, 2))) }
        assertFailsWith<IllegalArgumentException> { assembler.accept(listOf(event(1, 0, 1).copy(action = "delete"))) }
        assertEquals(1, assembler.accept(listOf(event(1, 0, 1).copy(action = "delete", data = null))).completeCursor)
    }
}
