package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.MyWeekGroup
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import app.assister.domain.impl.usecase.DefaultObserveMyWeekUseCase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class MyWeekTest {
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    private suspend fun RoomBoardRepository.board(id: ProjectId): Board = assertNotNull(observeBoard(id).first())
    private fun List<MyWeekGroup>.shape() = map { group -> group.projectName to group.cards.map { it.title } }

    @Test fun groupsCurrentWeekCardsInSidebarAndBoardOrderAndFollowsChanges() = runTest {
        val dir = Files.createTempDirectory("assister-my-week")
        val db = Room.databaseBuilder<AssisterDatabase>(name = dir.resolve("db").toString()).setDriver(BundledSQLiteDriver()).build()
        try {
            val clock = MutableClock(Instant.parse("2026-11-26T10:00:00Z"))
            val repo = RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val myWeek = DefaultObserveMyWeekUseCase(repo)
            suspend fun current() = myWeek().first()

            val work = repo.createProject("Работа", ProjectColor.Blue)
            val home = repo.createProject("Дом", ProjectColor.Pink, isPinned = true)
            val empty = repo.createProject("Пустой")
            repo.addColumn(work, "Своя")
            val (workCurrent, workNext, workLater, workCustom) = repo.board(work).columns.map { it.id }
            val homeCurrent = repo.board(home).columns[0].id
            listOf("W1", "W2", "W3").forEach { repo.addCard(workCurrent, it) }
            repo.addCard(workNext, "Следующая"); repo.addCard(workLater, "Позже"); repo.addCard(workCustom, "Своя карточка")
            repo.addCard(homeCurrent, "H1")
            repo.addCard(repo.board(empty).columns[1].id, "Не в текущей")
            val cards = repo.board(work).columns.flatMap { it.cards }.associateBy { it.title }
            val w1 = cards.getValue("W1").id
            val w2 = cards.getValue("W2").id

            // Закреплённый проект первым, порядок доски, только «Текущая неделя», проект без карточек не даёт группы.
            assertEquals(listOf("Дом" to listOf("H1"), "Работа" to listOf("W1", "W2", "W3")), current().shape())

            // Метаданные, статус, выполнено/всего и ссылки на исходную карточку и проект.
            assertTrue(repo.setCardDone(w2, true))
            assertTrue(repo.setCardDeadline(w1, LocalDate(2026, 11, 28)))
            assertTrue(repo.addChecklistItem(w1, "Пункт 1")); assertTrue(repo.addChecklistItem(w1, "Пункт 2"))
            val item = repo.board(work).columns[0].cards.first { it.id == w1 }.checklist.first().id
            assertTrue(repo.setChecklistItemDone(item, true))
            assertTrue(repo.addCardComment(w1, "Комментарий"))
            val workGroup = current().first { it.projectId == work }
            assertEquals(ProjectColor.Blue, workGroup.projectColor); assertEquals(1, workGroup.doneCount)
            val row = workGroup.cards.first()
            assertEquals(w1, row.id); assertEquals(work, row.projectId)
            assertEquals(LocalDate(2026, 11, 28), row.deadline)
            assertEquals(1 to 2, row.checklistDone to row.checklistTotal); assertEquals(1, row.commentCount)
            assertTrue(workGroup.cards.first { it.id == w2 }.isDone)

            // Перемещение в текущую неделю и из неё.
            assertTrue(repo.moveCard(cards.getValue("Следующая").id, workCurrent, w1))
            assertTrue(repo.moveCard(cards.getValue("W3").id, workNext, null))
            assertEquals(listOf("Следующая", "W1", "W2"), current().first { it.projectId == work }.cards.map { it.title })

            // Архивация проекта убирает группу, восстановление возвращает.
            repo.archiveProject(home)
            assertEquals(listOf("Работа"), current().map { it.projectName })
            repo.restoreProject(home)
            assertEquals(listOf("Дом", "Работа"), current().map { it.projectName })

            // Закрытие недели: выполненная уходит в архив, открытые переносятся, «Следующая неделя» поднимается.
            clock.instant = Instant.parse("2026-11-30T00:00:00Z")
            assertIs<CloseWeekResult.Closed>(DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(LocalDate(2026, 11, 23)))
            val after = current().first { it.projectId == work }
            assertEquals(listOf("Следующая", "W1", "W3"), after.cards.map { it.title })
            assertEquals(listOf(1, 1, 0), after.cards.map { it.carryCount })
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }
}
