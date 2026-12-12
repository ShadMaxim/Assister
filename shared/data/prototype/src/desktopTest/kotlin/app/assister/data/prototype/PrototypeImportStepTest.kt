package app.assister.data.prototype

import app.assister.core.platform.AppDirectories
import app.assister.core.database.DatabaseProfile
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
        override fun cloudDatabaseFile(accountId: String): String = error("Cloud profile is not used in this test")
        override val prototypeFile = prototype
    }

    @Test fun prototypeImportRunsFirstAndReadsPathFromAppDirectories() = runTest {
        val step = PrototypeImportStep(PrototypeImport(database.boardDao(), FixedClock()), directories(directory.resolve("assister.db").toString()), DatabaseProfile.Local)
        assertEquals(StartupOrder.PROTOTYPE_IMPORT, step.order)
        assertFalse(step.runsInBackground)
        assertEquals("Skipped(reason=нет файла прототипа)", step.run())
    }

    @Test fun prototypeImportIsSkippedWhereThereIsNoPrototype() = runTest {
        val step = PrototypeImportStep(PrototypeImport(database.boardDao(), FixedClock()), directories(prototype = null), DatabaseProfile.Local)
        assertEquals("базы прототипа на этой платформе нет", step.run())
    }
    @Test fun cloudProfileNeverReadsLocalPrototype() = runTest {
        val dirs = object : AppDirectories {
            override val databaseFile = "unused"
            override fun cloudDatabaseFile(accountId: String): String = "unused"
            override val prototypeFile: String? get() = error("Cloud startup accessed local prototype")
        }
        val step = PrototypeImportStep(PrototypeImport(database.boardDao(), FixedClock()), dirs, DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111"))
        assertEquals("импорт прототипа доступен только локальному профилю", step.run())
    }
}
