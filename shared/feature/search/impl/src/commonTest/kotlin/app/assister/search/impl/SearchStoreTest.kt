package app.assister.search.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.CardChange
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.SearchHit
import app.assister.domain.api.model.SearchMoveTarget
import app.assister.domain.api.model.SearchQuery
import app.assister.domain.api.model.SearchResult
import app.assister.domain.api.model.SearchTarget
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.usecase.MoveCardUseCase
import app.assister.domain.api.usecase.SearchUseCase
import app.assister.domain.api.usecase.SetCardDeadlineUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.search.api.SearchCommand
import app.assister.search.api.SearchIntent
import app.assister.search.impl.SearchStoreFactory
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class SearchStoreTest {
    @Test fun explicitCommandsDoNotSearchAndPlainTextStillSearches() = runTest {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val queries = mutableListOf<String>()
        val store = factory(StandardTestDispatcher(testScheduler), search = { query ->
            queries += query.text
            SearchResult(emptyList())
        }).create()
        try {
            store.accept(SearchIntent.EditQuery("Добавь проверить авторизацию"))
            advanceUntilIdle()
            assertEquals("Добавить карточку", store.state.textCommand)
            assertTrue(queries.isEmpty())
            store.accept(SearchIntent.EditQuery("Отметь выполненной проверить авторизацию"))
            assertEquals("Отметить карточку выполненной", store.state.textCommand)
            store.accept(SearchIntent.EditQuery("проверить авторизацию"))
            advanceUntilIdle()
            assertNull(store.state.textCommand)
            assertEquals(listOf("проверить авторизацию"), queries)
        } finally {
            store.dispose()
            isAssertOnMainThreadEnabled = previous
        }
    }

    @Test fun projectScopeSurvivesQueryAndArchiveChanges() = runTest {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val queries = mutableListOf<SearchQuery>()
        val project = ProjectId("project-one")
        val store = factory(StandardTestDispatcher(testScheduler), search = { queries += it; SearchResult(emptyList()) }).create(project)
        try {
            store.accept(SearchIntent.EditQuery("задача"))
            advanceUntilIdle()
            store.accept(SearchIntent.ToggleArchive)
            advanceUntilIdle()
            assertEquals(listOf(SearchQuery("задача", projectId = project), SearchQuery("задача", true, project)), queries)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = previous }
    }

    @Test fun activeAndArchiveFiltersChangeIndependently() = runTest {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val queries = mutableListOf<SearchQuery>()
        val store = factory(StandardTestDispatcher(testScheduler), search = { queries += it; SearchResult(emptyList()) }).create()
        try {
            store.accept(SearchIntent.EditQuery("задача")); advanceUntilIdle()
            store.accept(SearchIntent.ToggleArchive); advanceUntilIdle()
            store.accept(SearchIntent.ToggleActive); advanceUntilIdle()
            store.accept(SearchIntent.ToggleArchive); advanceUntilIdle()
            assertEquals(listOf(
                SearchQuery("задача"),
                SearchQuery("задача", includeArchive = true),
                SearchQuery("задача", includeArchive = true, includeActive = false),
                SearchQuery("задача", includeActive = false),
            ), queries)
        } finally { store.dispose(); isAssertOnMainThreadEnabled = previous }
    }

    @Test fun staleRepliesCannotReplaceNewResultsAndBothInputModesOpenTheSameTarget() = runTest {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val oldReply = CompletableDeferred<SearchResult>()
        val queries = mutableListOf<SearchQuery>()
        val opened = mutableListOf<SearchTarget>()
        fun hit(id: String): SearchHit {
            val project = ProjectId(id)
            return SearchHit.ProjectHit(project, id, ProjectColor.Green, false, 0, SearchTarget.Board(project))
        }
        val first = hit("first")
        val second = hit("second")
        val store = factory(StandardTestDispatcher(testScheduler), search = { query ->
            queries += query
            when {
                query.text == "старый" -> withContext(NonCancellable) { oldReply.await() }
                query.includeArchive -> SearchResult(listOf(first, second))
                else -> SearchResult(listOf(first), hiddenArchived = 1, firstHidden = second)
            }
        }).create()
        val labels = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { store.labels.collect { opened += it } }
        try {
            store.accept(SearchIntent.EditQuery("старый"))
            advanceUntilIdle()
            assertEquals(listOf(SearchQuery("старый")), queries)

            store.accept(SearchIntent.EditQuery("новый"))
            assertTrue(store.state.loading)
            store.accept(SearchIntent.OpenSelection)
            assertTrue(opened.isEmpty())
            advanceUntilIdle()
            assertEquals(1, store.state.result.hiddenArchived)

            store.accept(SearchIntent.ToggleArchive)
            advanceUntilIdle()
            oldReply.complete(SearchResult(listOf(hit("obsolete"))))
            advanceUntilIdle()
            assertFalse(store.state.loading)
            assertEquals(listOf(first, second), store.state.result.hits)
            assertEquals(listOf(SearchQuery("старый"), SearchQuery("новый"), SearchQuery("новый", true)), queries)

            store.accept(SearchIntent.SelectItem("project:second"))
            assertEquals(1, store.state.selectedIndex)
            store.accept(SearchIntent.SelectItem("project:missing"))
            assertEquals(1, store.state.selectedIndex)
            store.accept(SearchIntent.OpenSelection)
            store.accept(SearchIntent.OpenItem("project:second"))
            assertEquals(listOf(second.target, second.target), opened)

            store.accept(SearchIntent.EditQuery(""))
            assertTrue(store.state.result.hits.isEmpty())
            assertFalse(store.state.loading)
        } finally {
            oldReply.complete(SearchResult(emptyList()))
            labels.cancel()
            store.dispose()
            isAssertOnMainThreadEnabled = previous
        }
    }

    @Test fun completedCardOffersOnlyReopenAndOpen() {
        val project = ProjectId("p")
        val card = CardId("c")
        val completed = SearchHit.CardHit(card, "Задача", project, "Проект", true, null, false, 0,
            SearchTarget.Board(project, card), nextColumn = SearchMoveTarget(ColumnId("next"), "Следующая неделя"))
        assertEquals(listOf(SearchCommand.ToggleDone, SearchCommand.Open), completed.commands().map { it.command })
        assertEquals("Вернуть в работу", completed.commands().first().label)
        assertEquals(listOf(SearchCommand.ToggleDone, SearchCommand.MoveNext, SearchCommand.EditDeadline, SearchCommand.Open),
            completed.copy(isDone = false).commands().map { it.command })
        assertEquals(listOf(SearchCommand.Open), completed.copy(isArchived = true).commands().map { it.command })
    }

    @Test fun actionsRefreshBySelectedIdAndRejectUnavailableCommands() = runTest {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val project = ProjectId("p")
        val first = CardId("first")
        val second = CardId("second")
        val archived = CardId("archived")
        val next = SearchMoveTarget(ColumnId("next"), "Следующая неделя")
        fun card(id: CardId, isArchived: Boolean = false, target: SearchMoveTarget? = null) =
            SearchHit.CardHit(id, id.value, project, "Проект", false, null, isArchived, 0,
                if (isArchived) SearchTarget.ArchivedProjects(project) else SearchTarget.Board(project, id),
                nextColumn = target)
        var cards = listOf(card(first, target = next), card(second), card(archived, isArchived = true))
        val operations = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val store = factory(
            StandardTestDispatcher(testScheduler),
            search = { SearchResult(cards) },
            done = { id, done ->
                operations += "status:${id.value}:$done"
                gate.await()
                cards = cards.map { if (it.cardId == id) it.copy(isDone = done) else it }.reversed()
                CardChange(4)
            },
            move = { id, column, requireNext ->
                operations += "move:${id.value}:${column.value}:$requireNext"
                cards = cards.map { if (it.cardId == id) it.copy(nextColumn = null) else it }
                CardChange(5)
            },
            deadline = { id, date ->
                operations += "deadline:${id.value}:$date"
                cards = cards.map { if (it.cardId == id) it.copy(deadline = date) else it }
                true
            },
            undoAction = { id ->
                operations += "undo:$id"
                cards = cards.map { if (it.cardId == first) it.copy(nextColumn = next) else it }
                UndoResult.Applied
            },
        ).create()
        try {
            store.accept(SearchIntent.EditQuery("карточка"))
            advanceUntilIdle()
            store.accept(SearchIntent.RunCommand("card:second", SearchCommand.ToggleDone))
            assertTrue(operations.isEmpty())

            store.accept(SearchIntent.RunCommand("card:first", SearchCommand.ToggleDone))
            runCurrent()
            assertTrue(store.state.saving)
            store.accept(SearchIntent.RunCommand("card:first", SearchCommand.ToggleDone))
            gate.complete(Unit)
            runCurrent()
            assertEquals(listOf("status:first:true"), operations)
            assertEquals(first, assertIs<SearchHit.CardHit>(store.state.selected).cardId)
            assertTrue(assertIs<SearchHit.CardHit>(store.state.selected).isDone)

            store.accept(SearchIntent.RunCommand("card:first", SearchCommand.MoveNext))
            store.accept(SearchIntent.RunCommand("card:first", SearchCommand.EditDeadline))
            assertEquals(listOf("status:first:true"), operations)
            assertNull(store.state.deadline)
            store.accept(SearchIntent.RunCommand("card:first", SearchCommand.ToggleDone))
            runCurrent()
            assertFalse(assertIs<SearchHit.CardHit>(store.state.selected).isDone)
            store.accept(SearchIntent.RunCommand("card:first", SearchCommand.MoveNext))
            runCurrent()
            assertNull(assertIs<SearchHit.CardHit>(store.state.selected).nextColumn)
            store.accept(SearchIntent.RunCommand("card:first", SearchCommand.MoveNext))
            assertEquals(3, operations.size)
            assertEquals(5L, store.state.undo?.id)
            store.accept(SearchIntent.Undo(4))
            assertEquals(3, operations.size)
            store.accept(SearchIntent.Undo(5))
            runCurrent()
            assertNull(store.state.undo)
            assertEquals(next, assertIs<SearchHit.CardHit>(store.state.selected).nextColumn)

            store.accept(SearchIntent.RunCommand("card:first", SearchCommand.EditDeadline))
            store.accept(SearchIntent.EditDeadline("31.02.2027"))
            store.accept(SearchIntent.SaveDeadline())
            assertTrue(assertIs<app.assister.search.impl.SearchStore.Deadline>(store.state.deadline).invalid)
            store.accept(SearchIntent.EditDeadline("27.11.2026"))
            store.accept(SearchIntent.SaveDeadline())
            runCurrent()
            assertNull(store.state.deadline)
            assertEquals(LocalDate(2026, 11, 27), assertIs<SearchHit.CardHit>(store.state.selected).deadline)

            store.accept(SearchIntent.RunCommand("card:first", SearchCommand.EditDeadline))
            store.accept(SearchIntent.SaveDeadline(clear = true))
            runCurrent()
            assertNull(assertIs<SearchHit.CardHit>(store.state.selected).deadline)
            store.accept(SearchIntent.SelectItem("card:archived"))
            assertEquals(archived, assertIs<SearchHit.CardHit>(store.state.selected).cardId)
            store.accept(SearchIntent.RunCommand("card:archived", SearchCommand.ToggleDone))
            store.accept(SearchIntent.RunCommand("card:archived", SearchCommand.EditDeadline))
            assertNull(store.state.deadline)
            assertEquals(listOf(
                "status:first:true", "status:first:false", "move:first:next:true", "undo:5", "deadline:first:2026-11-27", "deadline:first:null",
            ), operations)
        } finally {
            gate.complete(Unit)
            store.dispose()
            isAssertOnMainThreadEnabled = previous
        }
    }

    @Test fun componentSendsDismissAndTextCommandToParent() = runTest {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = object : AppDispatchers {
            override val main = dispatcher
            override val mainImmediate = dispatcher
            override val default = dispatcher
            override val io = dispatcher
        }
        val lifecycle = com.arkivanov.essenty.lifecycle.LifecycleRegistry()
        lifecycle.resume()
        var dismissed = 0
        val edited = mutableListOf<String>()
        val component = DefaultSearchComponent(
            factory(dispatcher, search = { SearchResult(emptyList()) }), dispatchers,
            com.arkivanov.decompose.DefaultComponentContext(lifecycle = lifecycle),
            projectId = null, projectName = null, onOpen = {}, onDismiss = { dismissed++ }, onEditCommand = { edited += it },
        )
        try {
            component.onIntent(SearchIntent.EditTextCommand)
            assertTrue(edited.isEmpty())
            component.onIntent(SearchIntent.EditQuery("Добавь проверить авторизацию"))
            advanceUntilIdle()
            component.onIntent(SearchIntent.EditTextCommand)
            assertEquals(listOf("Добавь проверить авторизацию"), edited)
            // Esc, «назад» и щелчок вне поиска приходят одним интентом.
            component.onIntent(SearchIntent.Dismiss)
            assertEquals(1, dismissed)
        } finally {
            lifecycle.destroy()
            isAssertOnMainThreadEnabled = previous
        }
    }

    private fun factory(
        dispatcher: CoroutineDispatcher,
        search: SearchUseCase,
        done: suspend (CardId, Boolean) -> CardChange? = { _, _ -> error("unexpected status change") },
        move: suspend (CardId, ColumnId, Boolean) -> CardChange? = { _, _, _ -> error("unexpected move") },
        deadline: suspend (CardId, LocalDate?) -> Boolean = { _, _ -> error("unexpected deadline change") },
        undoAction: suspend (Long) -> UndoResult = { error("unexpected undo") },
    ): SearchStoreFactory {
        val setDeadline = deadline
        return SearchStoreFactory(
            DefaultStoreFactory(),
            object : AppDispatchers {
                override val main = dispatcher
                override val mainImmediate = dispatcher
                override val default = dispatcher
                override val io = dispatcher
            },
            search,
            object : MoveCardUseCase {
                override suspend fun invoke(cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean): Boolean =
                    withUndo(cardId, targetColumnId, beforeCardId, requireNextColumn) != null

                override suspend fun withUndo(cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean): CardChange? =
                    move(cardId, targetColumnId, requireNextColumn)
            },
            object : SetCardDeadlineUseCase {
                override suspend fun invoke(cardId: CardId, deadline: LocalDate?): Boolean = setDeadline(cardId, deadline)
            },
            object : SetCardDoneUseCase {
                override suspend fun invoke(cardId: CardId, isDone: Boolean): Boolean = withUndo(cardId, isDone) != null
                override suspend fun withUndo(cardId: CardId, isDone: Boolean): CardChange? = done(cardId, isDone)
            },
            object : UndoActionUseCase {
                override suspend fun invoke(id: Long) = undoAction(id)
            },
            app.assister.domain.impl.command.DefaultParseCommandUseCase(),
        )
    }
}
