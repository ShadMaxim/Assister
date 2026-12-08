package app.assister.quickadd.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.command.CommandCompletionResult
import app.assister.domain.api.command.CommandDates
import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.CommandExecutionRequest
import app.assister.domain.api.command.CommandExecutionResult
import app.assister.domain.api.command.CommandInputMode
import app.assister.domain.api.command.CommandMatchRank
import app.assister.domain.api.command.CommandMatches
import app.assister.domain.api.command.CommandParseResult
import app.assister.domain.api.command.CommandToken
import app.assister.domain.api.command.CommandTokenKind
import app.assister.domain.api.command.DeadlineResolution
import app.assister.domain.api.command.MatchedCommand
import app.assister.domain.api.command.ProjectCandidate
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.BoardColumn
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.quickadd.api.QuickAddChipKind
import app.assister.quickadd.api.QuickAddIntent
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class QuickAddStoreTest {
    private val home = Project(ProjectId("home"), "Дом")
    private val week = BoardColumn(ColumnId("week"), "Текущая неделя", ColumnKind.CurrentWeek, emptyList())
    private val parsed = mutableListOf<Pair<String, CommandInputMode>>()
    private val executed = mutableListOf<CommandExecutionRequest>()
    private var executeResult: CommandExecutionResult = CommandExecutionResult.CardCreated(CardId("c"), "Дом", "Текущая неделя", null, 7)

    private fun TestScope.store(activeProjectId: ProjectId? = null): QuickAddStore {
        val dispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = object : AppDispatchers {
            override val main = dispatcher
            override val mainImmediate = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        }
        val factory = QuickAddStoreFactory(
            DefaultStoreFactory(), dispatchers,
            parse = { text, mode ->
                parsed += text to mode
                when {
                    text.isBlank() -> CommandParseResult.Empty
                    text == "???" -> CommandParseResult.Unsupported
                    text.contains("#Дом") -> CommandParseResult.Parsed(CommandDraft.AddCard(text.substringBefore(" #"), "Дом"))
                    else -> CommandParseResult.Parsed(CommandDraft.AddCard(text))
                }
            },
            highlight = { text -> text.indexOf('#').takeIf { it >= 0 }?.let { listOf(CommandToken(CommandTokenKind.Project, it, text.length)) }.orEmpty() },
            dates = { CommandDates(it, null, DeadlineResolution.None) },
            match = { draft, activeProjectId ->
                val project = ProjectCandidate(home.id, home.name, CommandMatchRank.Exact)
                MatchedCommand(
                    draft,
                    if (draft.project != null || activeProjectId == home.id) CommandMatches.Found(listOf(project)) else CommandMatches.NotRequested,
                    CommandMatches.NotRequested, CommandMatches.NotRequested,
                )
            },
            execute = { request -> executed += request; executeResult },
            confirmCompletion = { _, _ -> CommandCompletionResult.CandidateUnavailable },
            observeProjects = object : ObserveProjectsUseCase { override fun invoke(): Flow<List<Project>> = flowOf(listOf(home)) },
            observeBoard = object : ObserveBoardUseCase { override fun invoke(projectId: ProjectId): Flow<Board?> = flowOf(Board(home, listOf(week))) },
            undoAction = object : UndoActionUseCase { override suspend fun invoke(id: Long) = UndoResult.Applied },
        )
        return factory.create(activeProjectId)
    }

    private fun check(block: suspend TestScope.(QuickAddStore) -> Unit) = runTest {
        val previous = isAssertOnMainThreadEnabled
        isAssertOnMainThreadEnabled = false
        val store = store()
        try {
            block(store)
        } finally {
            store.dispose()
            isAssertOnMainThreadEnabled = previous
        }
    }

    @Test fun plainTextAndCommandSyntaxGoThroughTheSameParserAndShowTheDestination() = check { store ->
        store.accept(QuickAddIntent.EditText("Купить молоко"))
        advanceUntilIdle()
        assertEquals(QuickAddStore.INBOX, store.state.preview.projectLabel)
        store.accept(QuickAddIntent.EditText("Купить молоко #Дом"))
        advanceUntilIdle()
        assertEquals("Дом", store.state.preview.projectLabel)
        assertEquals("Текущая неделя", store.state.preview.columnLabel)
        assertEquals(1, store.state.tokens.size)
        store.accept(QuickAddIntent.Submit)
        advanceTimeBy(1)
        assertTrue(parsed.all { it.second == CommandInputMode.QuickAdd })
        assertEquals(1, executed.size)
        assertEquals("Дом", executed.single().draft.project)
        val result = assertNotNull(store.state.result)
        assertEquals("Дом · Текущая неделя", result.destination)
        assertEquals(7L, result.undoId)
        // Повторная отправка не создаёт вторую запись.
        store.accept(QuickAddIntent.Submit)
        advanceTimeBy(1)
        assertEquals(1, executed.size)
    }

    @Test fun plainCardUsesOpenProject() = check { _ ->
        val activeStore = store(home.id)
        try {
            activeStore.accept(QuickAddIntent.EditText("Купить молоко"))
            advanceUntilIdle()
            assertEquals("Дом", activeStore.state.preview.projectLabel)
            activeStore.accept(QuickAddIntent.Submit)
            advanceUntilIdle()
            assertEquals(home.id, executed.single().activeProjectId)
            assertNull(executed.single().draft.project)
        } finally { activeStore.dispose() }
    }

    @Test fun unclearPhraseStaysInTheFieldAndChangesNothing() = check { store ->
        store.accept(QuickAddIntent.EditText("???"))
        advanceUntilIdle()
        store.accept(QuickAddIntent.Submit)
        advanceTimeBy(1)
        assertEquals("???", store.state.text)
        assertEquals("Не понял команду — поправьте текст", store.state.error)
        assertNull(store.state.result)
        assertTrue(executed.isEmpty())
    }

    @Test fun manualChoiceOverridesTheRecognizedProjectAndAmbiguityOpensTheChip() = check { store ->
        store.accept(QuickAddIntent.EditText("Купить молоко"))
        advanceUntilIdle()
        store.accept(QuickAddIntent.ChooseProject("home"))
        advanceUntilIdle()
        store.accept(QuickAddIntent.Submit)
        advanceTimeBy(1)
        assertEquals("Дом", executed.single().draft.project)

        executed.clear()
        executeResult = CommandExecutionResult.NeedsColumnSelection(emptyList())
        val fresh = store()
        try {
            fresh.accept(QuickAddIntent.EditText("Купить хлеб"))
            advanceUntilIdle()
            fresh.accept(QuickAddIntent.Submit)
            advanceTimeBy(1)
            assertEquals(QuickAddChipKind.Column, fresh.state.expanded)
            assertEquals("Выберите колонку", fresh.state.error)
            assertNull(fresh.state.result)
        } finally {
            fresh.dispose()
        }
    }
}
