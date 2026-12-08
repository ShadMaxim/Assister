package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.SearchHit
import app.assister.domain.api.model.SearchQuery
import app.assister.domain.api.model.SearchTarget
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.impl.usecase.DefaultCloseWeekUseCase
import app.assister.domain.impl.usecase.DefaultSearchUseCase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class SearchArchiveTest {
    private class MutableClock(var instant: Instant) : Clock { override fun now() = instant }

    private suspend fun RoomBoardRepository.board(id: ProjectId): Board = assertNotNull(observeBoard(id).first())

    @Test fun archiveIsHiddenCountedAndReachableWithWeekContext() = runTest {
        val dir = Files.createTempDirectory("assister-search-archive")
        val db = Room.databaseBuilder<AssisterDatabase>(name = dir.resolve("db").toString()).setDriver(BundledSQLiteDriver()).build()
        try {
            val clock = MutableClock(Instant.parse("2026-10-28T10:00:00Z"))
            val repo = RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
            val search = DefaultSearchUseCase(repo)
            val auth = repo.createProject("Авторизация")
            val current = repo.board(auth).columns.first().id
            repo.addCard(current, "Авторизация через Google")
            repo.addCard(current, "Авторизация по почте")
            val home = repo.createProject("Дом")
            repo.addCard(repo.board(home).columns.first().id, "Авторизация в роутере")
            val old = repo.createProject("Старая авторизация")
            repo.addCard(repo.board(old).columns.first().id, "Авторизация SMS")
            val inboxDone = assertNotNull(repo.addInboxCard("Авторизация банка", CardSource.Manual))
            val inboxOpen = assertNotNull(repo.addInboxCard("Авторизация в почте", CardSource.Manual))
            val google = repo.board(auth).columns.first().cards.first { it.title == "Авторизация через Google" }.id
            assertTrue(repo.setCardDeadline(google, LocalDate(2026, 10, 30)))
            assertTrue(repo.addChecklistItem(google, "Проверка"))
            assertTrue(repo.setCardDone(google, true))
            assertTrue(repo.setCardDone(inboxDone, true))
            repo.archiveProject(old)

            // Закрытие W44 отправляет выполненные карточки в архив недели.
            clock.instant = Instant.parse("2026-11-02T00:00:00Z")
            assertIs<CloseWeekResult.Closed>(DefaultCloseWeekUseCase(repo, clock) { TimeZone.UTC }(LocalDate(2026, 10, 26)))

            // Обычный поиск: архив скрыт, но посчитан, первое скрытое — с неделей.
            val normal = search(SearchQuery("авторизация"))
            assertTrue(normal.hits.none { it.isArchived })
            assertEquals(setOf("Авторизация", "Авторизация по почте", "Авторизация в роутере", "Авторизация в почте"), normal.hits.map { it.title }.toSet())
            assertEquals(4, normal.hiddenArchived)
            assertNotNull(normal.firstHidden)

            // С архивом: каждый результат с целью и недельным контекстом; активные раньше архивных в своей группе.
            val all = search(SearchQuery("авторизация", includeArchive = true))
            assertEquals(8, all.hits.size)
            assertEquals(listOf("Авторизация", "Старая авторизация"), all.hits.filterIsInstance<SearchHit.ProjectHit>().map { it.title })
            assertEquals(all.hits.sortedBy { it.matchRank }.map { it.title }, all.hits.map { it.title })
            all.hits.groupBy { it.matchRank }.values.forEach { group -> assertEquals(group.sortedBy { it.isArchived }, group) }
            fun card(title: String) = all.hits.filterIsInstance<SearchHit.CardHit>().single { it.title == title }
            val week = LocalDate(2026, 10, 26)
            assertEquals(SearchTarget.WeekArchive(auth, "Авторизация", week, google), card("Авторизация через Google").target)
            val googleHit = card("Авторизация через Google")
            assertEquals(44, googleHit.archivedWeekNumber)
            assertEquals(LocalDate(2026, 10, 30), googleHit.deadline)
            assertEquals(1, googleHit.checklistTotal)
            assertEquals(0, googleHit.checklistDone)
            assertEquals("Авторизац", googleHit.titleMatches.map(googleHit.title::substring).single())
            assertEquals(SearchTarget.InboxArchive(week, inboxDone), card("Авторизация банка").target)
            assertEquals(SearchTarget.Inbox(inboxOpen), card("Авторизация в почте").target)
            assertEquals(SearchTarget.ArchivedProjects(old), card("Авторизация SMS").target)
            assertNull(card("Авторизация SMS").archivedWeekNumber)
            assertEquals(SearchTarget.Board(home, card("Авторизация в роутере").cardId), card("Авторизация в роутере").target)
            assertEquals(SearchTarget.ArchivedProjects(old), all.hits.single { it.title == "Старая авторизация" }.target)

            // Независимые фильтры: только архив и выключенные обе области.
            val onlyArchive = search(SearchQuery("авторизация", includeArchive = true, includeActive = false))
            assertEquals(4, onlyArchive.hits.size)
            assertTrue(onlyArchive.hits.all { it.isArchived })
            assertTrue(search(SearchQuery("авторизация", includeActive = false)).hits.isEmpty())
            val scopedArchive = search(SearchQuery("авторизация", includeArchive = true, projectId = auth, includeActive = false))
            assertEquals(listOf("Авторизация через Google"), scopedArchive.hits.map { it.title })

            // Область проекта: его карточки, включая архив недель, без других проектов и «Входящих».
            val scoped = search(SearchQuery("авторизация", includeArchive = true, projectId = auth))
            assertEquals(listOf("Авторизация", "Авторизация по почте", "Авторизация через Google"), scoped.hits.map { it.title })
            val scopedNormal = search(SearchQuery("google", projectId = auth))
            assertEquals(emptyList(), scopedNormal.hits)
            assertEquals(1, scopedNormal.hiddenArchived)
            assertEquals("Авторизация через Google", scopedNormal.firstHidden?.title)

            // Возвращённая из архива карточка снова в обычной выдаче и ведёт на доску.
            repo.returnArchivedCard(google)
            val back = search(SearchQuery("google")).hits.single() as SearchHit.CardHit
            assertEquals(SearchTarget.Board(auth, google), back.target)
            assertEquals(CardId(google.value), back.cardId)
        } finally {
            db.close()
            dir.toFile().deleteRecursively()
        }
    }
}
