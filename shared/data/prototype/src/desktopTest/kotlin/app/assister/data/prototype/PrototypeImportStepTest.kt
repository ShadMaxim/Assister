package app.assister.data.prototype

import app.assister.core.platform.AppDirectories
import app.assister.core.startup.StartupOrder
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.test.runTest

class PrototypeImportStepTest {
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
}
