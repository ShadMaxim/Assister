package app.assister.data.board

import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.ProjectId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class RoomBoardRepositoryTest {
    private val database = inMemoryDatabase()
    private val dao = database.boardDao()
    private val repository = RoomBoardRepository(dao, FixedClock())

    @AfterTest
    fun tearDown() {
        database.close()
    }

    @Test
    fun newProjectGetsSystemColumnsInOrder() = runTest {
        val projectId = repository.createProject("Android")

        val board = assertNotNull(repository.observeBoard(projectId).first())
        assertEquals("Android", board.project.name)
        assertEquals(listOf("Текущая неделя", "Следующая неделя", "Позже"), board.columns.map { it.title })
        assertEquals(listOf(ColumnKind.CurrentWeek, ColumnKind.NextWeek, ColumnKind.Later), board.columns.map { it.kind })
    }

    @Test
    fun projectsAndCardsKeepCreationOrder() = runTest {
        repository.createProject("Android")
        val assister = repository.createProject("Assister")
        val current = assertNotNull(repository.observeBoard(assister).first()).columns.first()

        listOf("Первая", "Вторая", "Третья").forEach { repository.addCard(current.id, it) }
        repository.addColumn(assister, "На проверке")

        assertEquals(listOf("Android", "Assister"), repository.observeProjects().first().map { it.name })
        val board = assertNotNull(repository.observeBoard(assister).first())
        assertEquals(listOf("Первая", "Вторая", "Третья"), board.columns.first().cards.map { it.title })
        assertEquals("На проверке", board.columns.last().title)
        assertEquals(ColumnKind.Custom, board.columns.last().kind)
    }

    @Test
    fun doneStatusIsStoredWithJournalOperation() = runTest {
        val projectId = repository.createProject("Дом")
        val column = assertNotNull(repository.observeBoard(projectId).first()).columns.first()
        repository.addCard(column.id, "Оплатить интернет")
        val card = assertNotNull(repository.observeBoard(projectId).first()).columns.first().cards.single()

        repository.setCardDone(card.id, isDone = true)

        assertTrue(assertNotNull(repository.observeBoard(projectId).first()).columns.first().cards.single().isDone)
        val operations = dao.operationsFor(card.id.value)
        assertEquals(listOf(OperationAction.CREATE, OperationAction.SET), operations.map { it.action })
        assertEquals(EntityType.CARD, operations.last().entityType)
        assertEquals("is_done", operations.last().field)
        assertEquals("true", operations.last().value)
        assertNull(operations.last().syncedAt, "операция ждёт отправки")
    }

    @Test
    fun boardOfMissingProjectIsNull() = runTest {
        assertNull(repository.observeBoard(ProjectId("missing")).first())
    }
}
