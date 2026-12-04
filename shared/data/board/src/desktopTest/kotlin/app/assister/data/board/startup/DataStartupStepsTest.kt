package app.assister.data.board.startup

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.startup.StartupOrder
import app.assister.data.board.SearchIndexer
import app.assister.data.board.inMemoryDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest

class DataStartupStepsTest {
    private val database = inMemoryDatabase()

    @AfterTest
    fun tearDown() {
        database.close()
    }

    @Test fun searchIndexIsRebuiltInBackgroundAfterOtherSteps() = runTest {
        val dispatchers = object : AppDispatchers {
            override val main = Dispatchers.Unconfined
            override val mainImmediate = Dispatchers.Unconfined
            override val io = Dispatchers.Unconfined
            override val default = Dispatchers.Unconfined
        }
        val step = SearchIndexStep(SearchIndexer(database.boardDao(), dispatchers))
        assertEquals(StartupOrder.SEARCH_INDEX, step.order)
        assertTrue(step.runsInBackground)
        assertTrue(step.run() in setOf("перестроен", "актуален"))
    }
}
