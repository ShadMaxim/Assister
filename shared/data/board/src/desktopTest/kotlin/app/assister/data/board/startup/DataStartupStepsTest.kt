package app.assister.data.board.startup

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.platform.AppDirectories
import app.assister.core.startup.StartupOrder
import app.assister.data.board.FixedClock
import app.assister.data.board.SearchIndexer
import app.assister.data.board.inMemoryDatabase
import app.assister.data.board.prototype.PrototypeImport
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest

class DataStartupStepsTest {
    private val database = inMemoryDatabase()
    private val directory = Files.createTempDirectory("assister-startup-test")

    @AfterTest
    fun tearDown() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    private fun directories(prototype: String?) = object : AppDirectories {
        override val databaseFile = directory.resolve("assister-room.db").toString()
        override val prototypeFile = prototype
    }

    @Test fun prototypeImportRunsFirstAndReadsPathFromAppDirectories() = runTest {
        val step = PrototypeImportStep(PrototypeImport(database.boardDao(), FixedClock()), directories(directory.resolve("assister.db").toString()))
        assertEquals(StartupOrder.PROTOTYPE_IMPORT, step.order)
        assertFalse(step.runsInBackground)
        assertEquals("Skipped(reason=нет файла прототипа)", step.run())
    }

    @Test fun prototypeImportIsSkippedWhereThereIsNoPrototype() = runTest {
        val step = PrototypeImportStep(PrototypeImport(database.boardDao(), FixedClock()), directories(prototype = null))
        assertEquals("базы прототипа на этой платформе нет", step.run())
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
