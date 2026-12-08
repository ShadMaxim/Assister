package app.assister.data.board

import app.assister.domain.api.model.CardSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

class DeadlineReminderCardsTest {
    @Test
    fun onlyActiveIncompleteCardsWithDeadlinesAreIncluded() = runTest {
        val db = inMemoryDatabase()
        try {
            val repo = RoomBoardRepository(db.boardDao(), FixedClock(), db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val project = repo.createProject("Проект")
            val column = assertNotNull(repo.observeBoard(project).first()).columns.first().id
            repo.addCard(column, "Активная")
            repo.addCard(column, "Выполненная")
            repo.addCard(column, "Удалённая")
            repo.addCard(column, "Без даты")
            val cards = assertNotNull(repo.observeBoard(project).first()).columns.first().cards.associateBy { it.title }
            val date = LocalDate(2026, 12, 8)
            listOf("Активная", "Выполненная", "Удалённая").forEach { repo.setCardDeadline(cards.getValue(it).id, date) }
            repo.setCardDone(cards.getValue("Выполненная").id, true)
            repo.deleteCard(cards.getValue("Удалённая").id)
            val inbox = assertNotNull(repo.addInboxCard("Входящая", CardSource.Manual))
            repo.setInboxCardDeadline(inbox, date)
            assertEquals(setOf("Активная", "Входящая"), db.boardDao().observeReminderCards().first().map { it.title }.toSet())
            repo.archiveProject(project)
            assertEquals(setOf("Входящая"), db.boardDao().observeReminderCards().first().map { it.title }.toSet())
        } finally { db.close() }
    }
}
