package app.assister.domain.impl.command

import app.assister.domain.api.command.CommandDates
import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.CommandExecutionRequest
import app.assister.domain.api.command.CommandExecutionResult
import app.assister.domain.api.command.CommandMatches
import app.assister.domain.api.command.DeadlineResolution
import app.assister.domain.api.command.MatchCommandUseCase
import app.assister.domain.api.command.MatchedCommand
import app.assister.domain.api.command.ProjectCandidate
import app.assister.domain.api.command.ResolveCommandDatesUseCase
import app.assister.domain.api.command.CommandCardCreation
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.BoardColumn
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.repository.BoardRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ExecuteCommandTest {
    private val project = Project(ProjectId("android"), "Android")
    private val current = BoardColumn(ColumnId("current"), "Текущая неделя", ColumnKind.CurrentWeek, emptyList())
    private val next = BoardColumn(ColumnId("next"), "Следующая неделя", ColumnKind.NextWeek, emptyList())
    private val added = mutableListOf<String>()
    private val repository = Proxy.newProxyInstance(BoardRepository::class.java.classLoader, arrayOf(BoardRepository::class.java)) { _, method, args ->
        when (method.name) {
            else -> when {
                method.name == "observeProjects" -> flowOf(listOf(project))
                method.name.startsWith("createProject") -> "new".also { added += "project:${args!![0]}" }
                method.name.startsWith("observeBoard") -> flowOf(Board(project, listOf(current, next)))
                method.name.startsWith("addCommandCard") -> CommandCardCreation(CardId("card-${added.size}"), 42L).also { added += "board:${args!![0]}:${args[1]}:${args[2]}" }
                method.name.startsWith("addCommandInboxCard") -> CommandCardCreation(CardId("inbox"), 43L).also { added += "inbox:${args!![0]}:${args[1]}" }
                method.name.startsWith("addColumn") -> Unit.also { added += "column:${args!![0]}:${args[1]}" }
                else -> error("Unexpected ${method.name}")
            }
        }
    } as BoardRepository

    private fun executor(draft: CommandDraft, projects: CommandMatches<ProjectCandidate>) = DefaultExecuteCommandUseCase(
        ResolveCommandDatesUseCase { add -> CommandDates(add, null, DeadlineResolution.Date(LocalDate(2026, 12, 4))) },
        MatchCommandUseCase { _, _ -> MatchedCommand(draft, projects, CommandMatches.NotRequested, CommandMatches.NotRequested) },
        repository,
    )

    @Test fun createsOnlyNewNamedProjects() = runBlocking {
        suspend fun create(name: String): CommandExecutionResult {
            val draft = CommandDraft.CreateProject(name)
            return executor(draft, CommandMatches.NotRequested)(CommandExecutionRequest(draft, null, CardSource.Voice))
        }
        assertIs<CommandExecutionResult.ProjectExists>(create("android"))
        assertIs<CommandExecutionResult.ProjectCreated>(create("Работа"))
        assertEquals(listOf("project:Работа"), added)
    }

    @Test fun addsToCurrentOrNextAndFallsBackToInbox() = runBlocking {
        val active = CommandMatches.Found(listOf(ProjectCandidate(project.id, project.name, app.assister.domain.api.command.CommandMatchRank.Exact)))
        val currentResult = executor(CommandDraft.AddCard("Текущая"), active)(CommandExecutionRequest(CommandDraft.AddCard("ignored"), project.id, CardSource.Manual))
        assertEquals("board:current:Текущая:2026-12-04", added.last())
        assertEquals("Текущая неделя", assertIs<CommandExecutionResult.CardCreated>(currentResult).columnName)
        executor(CommandDraft.AddCard("Следующая", plannedWeek = app.assister.domain.api.command.PlannedWeek.Next), active)(CommandExecutionRequest(CommandDraft.AddCard("ignored"), project.id, CardSource.Voice))
        assertEquals("board:next:Следующая:2026-12-04", added.last())
        val inbox = executor(CommandDraft.AddCard("Без проекта"), CommandMatches.NotRequested)(CommandExecutionRequest(CommandDraft.AddCard("ignored"), null, CardSource.Manual))
        assertEquals("inbox:Без проекта:2026-12-04", added.last())
        assertEquals(null, assertIs<CommandExecutionResult.CardCreated>(inbox).projectName)
    }

    @Test fun columnWithoutProjectRequestsProject() = runBlocking {
        val draft = CommandDraft.CreateColumn("На проверке")
        val result = executor(draft, CommandMatches.NotRequested)(CommandExecutionRequest(draft, null, CardSource.Manual))
        assertIs<CommandExecutionResult.NeedsProject>(result)
        Unit
    }
}
