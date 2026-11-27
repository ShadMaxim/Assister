package app.assister.data.prototype

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.ColumnKind
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest

/** Работает с временным файлом базы: настоящая база прототипа не затрагивается. */
@OptIn(ExperimentalCoroutinesApi::class)
class PrototypeBoardRepositoryTest {
    private val directory = Files.createTempDirectory("assister-prototype-test")
    private val file = directory.resolve("assister.db")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun newProjectGetsSystemColumnsWithKinds() = runTest {
        val repository = repository(StandardTestDispatcher(testScheduler))

        val projectId = repository.createProject("Android")
        val board = requireNotNull(repository.observeBoard(projectId).first())

        assertEquals("Android", board.project.name)
        assertEquals(listOf(ColumnKind.CurrentWeek, ColumnKind.NextWeek, ColumnKind.Later), board.columns.map { it.kind })
        assertEquals(listOf("Android"), repository.observeProjects().first().map { it.name })
    }

    @Test
    fun cardsAndCustomColumnsArePersisted() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = repository(dispatcher)
        val projectId = repository.createProject("Assister")
        repository.addColumn(projectId, "На проверке")
        val current = requireNotNull(repository.observeBoard(projectId).first()).columns.first()

        repository.addCard(current.id, "Схема БД под синхронизацию")
        val card = requireNotNull(repository.observeBoard(projectId).first()).columns.first().cards.single()
        repository.setCardDone(card.id, isDone = true)

        val reopened = repository(dispatcher)
        val board = requireNotNull(reopened.observeBoard(projectId).first())
        assertTrue(board.columns.first().cards.single().isDone)
        assertEquals(ColumnKind.Custom, board.columns.last().kind)
        assertEquals("На проверке", board.columns.last().title)
    }

    @Test
    fun missingProjectHasNoBoard() = runTest {
        val repository = repository(StandardTestDispatcher(testScheduler))

        assertNull(repository.observeBoard(app.assister.domain.api.model.ProjectId("missing")).first())
    }

    private fun repository(dispatcher: CoroutineDispatcher) = PrototypeBoardRepository(
        database = PrototypeDatabase.open(file),
        dispatchers = TestDispatchers(dispatcher),
    )

    private class TestDispatchers(dispatcher: CoroutineDispatcher) : AppDispatchers {
        override val main = dispatcher
        override val mainImmediate = dispatcher
        override val io = dispatcher
        override val default = dispatcher
    }
}
