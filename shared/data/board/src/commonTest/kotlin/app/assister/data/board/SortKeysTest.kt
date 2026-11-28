package app.assister.data.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SortKeysTest {

    @Test
    fun sequenceIsStrictlyIncreasing() {
        val keys = SortKeys.sequence(200)

        assertEquals(keys.sorted(), keys)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun keyBetweenNeighboursKeepsOrder() {
        val (first, second) = SortKeys.sequence(2)

        val middle = SortKeys.between(first, second)

        assertTrue(first < middle && middle < second, "$first < $middle < $second")
    }

    @Test
    fun repeatedInsertsAtTheSamePlaceNeverCollide() {
        var low = SortKeys.after(null)
        val high = SortKeys.after(low)
        repeat(100) {
            val key = SortKeys.between(low, high)
            assertTrue(low < key && key < high)
            low = key
        }
    }

    @Test
    fun insertingAtTheStartGoesBeforeEverything() {
        var first = SortKeys.after(null)
        repeat(100) {
            val key = SortKeys.between(null, first)
            assertTrue(key < first)
            assertTrue(!key.endsWith("0"), "ключ не должен заканчиваться нулём: $key")
            first = key
        }
    }

    @Test
    fun wrongOrderIsRejected() {
        val (first, second) = SortKeys.sequence(2)

        assertFailsWith<IllegalArgumentException> { SortKeys.between(second, first) }
    }
}
