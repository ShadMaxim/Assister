package app.assister.data.board

import app.assister.domain.api.model.CardHistoryKind
import app.assister.domain.api.model.SearchHit
import app.assister.domain.api.model.SearchMoveTarget
import app.assister.domain.api.model.UndoKind
import app.assister.domain.api.model.UndoResult
import app.assister.domain.impl.usecase.DefaultMoveCardUseCase
import app.assister.domain.impl.usecase.DefaultSetCardDeadlineUseCase
import app.assister.domain.impl.usecase.DefaultSetCardDoneUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

class SearchActionsTest {
    @Test fun projectedDestinationUsesBoardOrderAndWritesOnlyWhileCardIsActive() = runTest {
        val database = inMemoryDatabase()
        try {
            var now = Instant.parse("2026-11-28T12:00:00Z")
            val clock = object : Clock { override fun now() = now }
            val repo = RoomBoardRepository(
                database.boardDao(), clock, database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao(),
            )
            val move = DefaultMoveCardUseCase(repo)
            val deadline = DefaultSetCardDeadlineUseCase(repo)
            val done = DefaultSetCardDoneUseCase(repo)
            val project = repo.createProject("Проект")
            val (current, next, later) = assertNotNull(repo.observeBoard(project).first()).columns
            repo.addCard(current.id, "Найденная")
            repo.addCard(current.id, "Удаляемая")
            repo.addCard(next.id, "Соседняя")
            suspend fun found() = repo.search("найденная").filterIsInstance<SearchHit.CardHit>().single()
            val hit = found()
            val id = hit.cardId
            val deleted = repo.search("удаляемая").filterIsInstance<SearchHit.CardHit>().single().cardId
            val date = LocalDate(2026, 12, 4)

            assertEquals(SearchMoveTarget(next.id, next.title), hit.nextColumn)
            assertFalse(move(id, later.id, null, requireNextColumn = true))
            assertTrue(deadline(id, date))
            now += 1.minutes
            val moveId = assertNotNull(move.withUndo(id, next.id, null, requireNextColumn = true)?.undoId)
            assertFalse(move(id, next.id, null, requireNextColumn = true))
            assertEquals(date, found().deadline)
            assertEquals(SearchMoveTarget(later.id, later.title), found().nextColumn)
            val updated = assertNotNull(repo.observeBoard(project).first())
            assertEquals(listOf("Соседняя", hit.title), updated.columns[1].cards.map { it.title })
            assertTrue(updated.columns[1].cards.last().history.any { it.kind == CardHistoryKind.Moved })
            val moveUndo = assertNotNull(repo.observeLatestUndo().first())
            assertEquals(UndoKind.Move, moveUndo.kind)
            assertEquals(moveId, moveUndo.id)
            assertEquals(UndoResult.Applied, repo.undoAction(moveId))

            now += 1.minutes
            val statusId = assertNotNull(done.withUndo(id, true)?.undoId)
            assertNull(done.withUndo(id, true)?.undoId)
            assertTrue(found().isDone)
            val statusUndo = assertNotNull(repo.observeLatestUndo().first())
            assertEquals(UndoKind.Status, statusUndo.kind)
            assertEquals(statusId, statusUndo.id)
            assertEquals(UndoResult.Applied, repo.undoAction(statusId))
            assertFalse(found().isDone)

            assertTrue(move(id, next.id, null, requireNextColumn = true))
            assertTrue(move(id, later.id, null, requireNextColumn = true))
            assertNull(found().nextColumn)
            assertTrue(repo.deleteCard(deleted))
            assertFalse(done(deleted, true))
            assertFalse(deadline(deleted, date))
            assertFalse(move(deleted, next.id, null, requireNextColumn = true))
            assertTrue(repo.search("удаляемая").isEmpty())

            repo.archiveProject(project)
            assertTrue(found().isArchived)
            assertNull(found().nextColumn)
            assertFalse(done(id, true))
            assertFalse(deadline(id, null))
            assertFalse(move(id, next.id, null, requireNextColumn = true))
            assertEquals(date, found().deadline)
            val operations = database.boardDao().operationsFor(id.value)
            assertEquals(listOf(date.toString()), operations.filter { it.field == "deadline" }.map { it.value })
            assertEquals(listOf("false", "true"), operations.filter { it.field == "is_done" }
                .mapNotNull { it.value }.sorted())
        } finally {
            database.close()
        }
    }
}
