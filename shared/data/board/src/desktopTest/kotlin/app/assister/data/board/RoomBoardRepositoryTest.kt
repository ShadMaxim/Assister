package app.assister.data.board

import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.model.ProjectId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class RoomBoardRepositoryTest {
    private val database = inMemoryDatabase()
    private val dao = database.boardDao()
    private val repository = RoomBoardRepository(dao, FixedClock(), database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())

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
    fun projectOptionsArePersistedWithCreation() = runTest {
        val id = repository.createProject("Книги", ProjectColor.Blue, true)
        val board = assertNotNull(repository.observeBoard(id).first())
        assertEquals(ProjectColor.Blue, board.project.color)
        assertTrue(board.project.isPinned)
        assertEquals(3, board.columns.size)
        val operations = dao.operationsFor(id.value)
        assertEquals("blue", operations.single { it.field == "color" }.value)
        assertEquals("true", operations.single { it.field == "is_pinned" }.value)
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
        assertEquals(setOf(OperationAction.CREATE, OperationAction.SET), operations.map { it.action }.toSet())
        val operation = operations.single { it.action == OperationAction.SET }
        assertEquals(EntityType.CARD, operation.entityType)
        assertEquals("is_done", operation.field)
        assertEquals("true", operation.value)
        assertNull(operation.syncedAt, "операция ждёт отправки")
    }

    @Test
    fun archiveAndRestoreAreIdempotentAndKeepBoardAndHistory() = runTest {
        val id = repository.createProject("Книги", ProjectColor.Blue, true)
        val column = assertNotNull(repository.observeBoard(id).first()).columns.first()
        repository.addCard(column.id, "Прочитать")
        val original = assertNotNull(repository.observeBoard(id).first())
        val cardId = original.columns.first().cards.single().id
        repository.setCardDone(cardId, true)
        val history = dao.operationsFor(cardId.value)
        val conflictingOperation = history.first()
        assertFailsWith<Exception> { dao.setProjectArchive(id.value, 42, 42, conflictingOperation) }
        assertEquals(id, repository.observeProjects().first().single().id)
        repository.archiveProject(id)
        repository.archiveProject(id)
        assertTrue(repository.observeProjects().first().isEmpty())
        assertNull(repository.observeBoard(id).first())
        val archived = repository.observeArchivedProjects().first().single()
        assertEquals(id, archived.id)
        assertNotNull(archived.archivedAt)
        assertEquals(ProjectColor.Blue, archived.color)
        assertTrue(archived.isPinned)
        repository.restoreProject(id)
        repository.restoreProject(id)
        assertTrue(repository.observeArchivedProjects().first().isEmpty())
        val restored = assertNotNull(repository.observeBoard(id).first())
        assertEquals(original.columns.map { it.id }, restored.columns.map { it.id })
        assertTrue(restored.columns.first().cards.single().isDone)
        assertEquals(history, dao.operationsFor(cardId.value))
        val operations = dao.operationsFor(id.value).filter { it.field == "archived_at" }
        assertEquals(2, operations.size)
        assertEquals(1, operations.count { it.value == null })
        assertEquals(1, operations.count { it.value != null })
        repository.archiveProject(ProjectId("missing"))
        repository.restoreProject(ProjectId("missing"))
        assertTrue(dao.operationsFor("missing").isEmpty())
    }

    @Test
    fun deletingArchivedProjectIsAtomicAndDoesNotTouchOtherProjects() = runTest {
        val id = repository.createProject("Удаляемый")
        val other = repository.createProject("Другой")
        val column = assertNotNull(repository.observeBoard(id).first()).columns.first()
        repository.addCard(column.id, "Карточка")
        val card = assertNotNull(repository.observeBoard(id).first()).columns.first().cards.single()
        assertEquals(false, repository.deleteArchivedProject(id))
        assertNotNull(repository.observeBoard(id).first())
        repository.archiveProject(id)
        val existingOperation = dao.operationsFor(card.id.value).first()
        assertFailsWith<Exception> { dao.deleteArchivedProject(id.value, 42, existingOperation) }
        assertEquals(id, repository.observeArchivedProjects().first().single().id)
        assertEquals(3, dao.observeColumns(id.value).first().size)
        assertEquals(1, dao.observeCards(id.value).first().size)
        assertEquals(true, repository.deleteArchivedProject(id))
        assertEquals(false, repository.deleteArchivedProject(id))
        assertEquals(emptyList(), repository.observeArchivedProjects().first())
        assertEquals(emptyList(), dao.observeColumns(id.value).first())
        assertEquals(emptyList(), dao.observeCards(id.value).first())
        assertEquals(other, repository.observeProjects().first().single().id)
        assertNotNull(repository.observeBoard(other).first())
        assertEquals(1, dao.operationsFor(id.value).count { it.action == OperationAction.DELETE })
        assertEquals(1, dao.operationsFor(card.id.value).size)
        repository.restoreProject(id)
        assertNull(repository.observeBoard(id).first())
        assertEquals(false, repository.deleteArchivedProject(ProjectId("missing")))
    }

    @Test
    fun cannotDeleteProjectRestoredAfterConfirmation() = runTest {
        val id = repository.createProject("Проект")
        repository.archiveProject(id)
        repository.restoreProject(id)
        assertEquals(false, repository.deleteArchivedProject(id))
        assertNotNull(repository.observeBoard(id).first())
        assertEquals(0, dao.operationsFor(id.value).count { it.action == OperationAction.DELETE })
    }

    @Test
    fun boardOfMissingProjectIsNull() = runTest {
        assertNull(repository.observeBoard(ProjectId("missing")).first())
    }
}
