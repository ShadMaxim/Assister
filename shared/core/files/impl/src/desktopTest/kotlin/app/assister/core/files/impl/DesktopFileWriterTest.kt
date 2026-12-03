package app.assister.core.files.impl

import app.assister.core.coroutines.AppDispatchers
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest

class DesktopFileWriterTest {
    private val dispatchers = object : AppDispatchers {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val mainImmediate: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Test fun writerReplacesFileAtomicallyAndLeavesNoTemporaryFiles() = runTest {
        val dir = Files.createTempDirectory("assister-export")
        try {
            val target = dir.resolve("out.json")
            Files.writeString(target, "старое")
            DesktopFileWriter(dispatchers).writeText(target.toString(), "новое")
            assertEquals("новое", Files.readString(target))
            assertEquals(listOf("out.json"), Files.list(dir).use { s -> s.map { it.fileName.toString() }.toList() })
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun writerFailureLeavesNoPartialResult() = runTest {
        val dir = Files.createTempDirectory("assister-export")
        try {
            // Каталога нет: запись невозможна, ничего не создаётся.
            assertFails { DesktopFileWriter(dispatchers).writeText(dir.resolve("missing/out.json").toString(), "x") }
            // Цель — непустой каталог: замена невозможна, цель и временные файлы не страдают.
            val blocker = dir.resolve("blocked").also { Files.createDirectory(it); Files.writeString(it.resolve("keep"), "1") }
            assertFails { DesktopFileWriter(dispatchers).writeText(blocker.toString(), "x") }
            assertEquals("1", Files.readString(blocker.resolve("keep")))
            assertEquals(listOf("blocked"), Files.list(dir).use { s -> s.map { it.fileName.toString() }.toList() })
        } finally { dir.toFile().deleteRecursively() }
    }
}
