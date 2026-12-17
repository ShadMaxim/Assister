package app.assister.domain.impl.command

import app.assister.domain.api.command.CommandDates
import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.CommandExecutionRequest
import app.assister.domain.api.command.CommandExecutionResult
import app.assister.domain.api.command.CommandMatches
import app.assister.domain.api.command.DeadlineResolution
import app.assister.domain.api.command.ExecuteCommandUseCase
import app.assister.domain.api.command.MatchCommandUseCase
import app.assister.domain.api.command.MatchedCommand
import app.assister.domain.api.command.PlannedWeek
import app.assister.domain.api.command.ProjectCandidate
import app.assister.domain.api.command.ResolveCommandDatesUseCase
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.repository.BoardRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.first

/** Создаёт проекты, колонки и карточки. Завершение карточки требует отдельного подтверждения. */
@ContributesBinding(AppScope::class)
class DefaultExecuteCommandUseCase(
    private val dates: ResolveCommandDatesUseCase,
    private val match: MatchCommandUseCase,
    private val repository: BoardRepository,
) : ExecuteCommandUseCase {
    override suspend fun invoke(request: CommandExecutionRequest): CommandExecutionResult {
        val matched = match(request.draft, request.activeProjectId)
        return when (val draft = matched.draft) {
            is CommandDraft.CreateProject -> {
                val name = draft.title?.trim()?.takeIf { it.isNotEmpty() } ?: return CommandExecutionResult.NoMatch("")
                if (repository.observeProjects().first().any { it.archivedAt == null && it.name.equals(name, ignoreCase = true) }) {
                    return CommandExecutionResult.ProjectExists(name)
                }
                CommandExecutionResult.ProjectCreated(repository.createProject(name), name)
            }
            is CommandDraft.AddCard -> addCard(request, matched, dates(draft))
            is CommandDraft.CreateColumn -> addColumn(matched, draft)
            is CommandDraft.CompleteCard -> completeCard(matched)
        }
    }

    private suspend fun addCard(
        request: CommandExecutionRequest,
        matched: MatchedCommand,
        dates: CommandDates,
    ): CommandExecutionResult {
        when (val deadline = dates.deadline) {
            is DeadlineResolution.Ambiguous -> return CommandExecutionResult.NeedsDeadlineSelection(deadline.options)
            is DeadlineResolution.Invalid -> return CommandExecutionResult.InvalidDeadline(deadline.expression)
            DeadlineResolution.None, is DeadlineResolution.Date -> Unit
        }
        val title = matched.draft.title ?: return CommandExecutionResult.NoMatch("")
        val resolvedDeadline = dates.deadline as? DeadlineResolution.Date
        val deadline = resolvedDeadline?.value
        // Без контекста проекта добавление попадает во «Входящие».
        if (matched.projects == CommandMatches.NotRequested) {
            val created = repository.addCommandInboxCardWithTime(title, deadline, resolvedDeadline?.time, request.source) ?: return CommandExecutionResult.NoMatch(title)
            return CommandExecutionResult.CardCreated(created.id, null, null, deadline, created.undoId)
        }
        val project = when (val resolution = projectResolution(matched.projects, matched.draft)) {
            is ProjectResolution.Found -> resolution.value
            is ProjectResolution.Result -> return resolution.value
        }
        val board = repository.observeBoard(project.id).first() ?: return CommandExecutionResult.NoMatch(project.name)
        val selected = when (val columns = matched.columns) {
            is CommandMatches.Found -> when (columns.candidates.size) {
                1 -> board.columns.firstOrNull { it.id == columns.candidates.single().id }
                else -> return CommandExecutionResult.NeedsColumnSelection(columns.candidates)
            }
            is CommandMatches.NoMatch -> return CommandExecutionResult.NoMatch(columns.query)
            CommandMatches.NotRequested -> board.columns.firstOrNull {
                it.kind == if (dates.draft.plannedWeek == PlannedWeek.Next) ColumnKind.NextWeek else ColumnKind.CurrentWeek
            }
        } ?: return CommandExecutionResult.NoMatch(title)
        val created = repository.addCommandCardWithTime(selected.id, title, deadline, resolvedDeadline?.time, request.source) ?: return CommandExecutionResult.NoMatch(title)
        return CommandExecutionResult.CardCreated(created.id, board.project.name, selected.title, deadline, created.undoId)
    }

    private suspend fun addColumn(matched: MatchedCommand, draft: CommandDraft.CreateColumn): CommandExecutionResult {
        val title = draft.title ?: return CommandExecutionResult.NoMatch("")
        val project = when (val resolution = projectResolution(matched.projects, draft)) {
            is ProjectResolution.Found -> resolution.value
            is ProjectResolution.Result -> return resolution.value
        }
        repository.addColumn(project.id, title)
        return CommandExecutionResult.ColumnCreated(project.id, project.name, title)
    }

    private fun completeCard(matched: MatchedCommand): CommandExecutionResult = when (val cards = matched.cards) {
        is CommandMatches.Found -> CommandExecutionResult.RequiresConfirmation(cards.candidates)
        is CommandMatches.NoMatch -> CommandExecutionResult.NoMatch(cards.query)
        CommandMatches.NotRequested -> CommandExecutionResult.NoMatch("")
    }

    private fun projectResolution(matches: CommandMatches<ProjectCandidate>, draft: CommandDraft): ProjectResolution = when (matches) {
        is CommandMatches.Found -> when (matches.candidates.size) {
            1 -> ProjectResolution.Found(matches.candidates.single())
            else -> ProjectResolution.Result(CommandExecutionResult.NeedsProjectSelection(matches.candidates))
        }
        is CommandMatches.NoMatch -> ProjectResolution.Result(CommandExecutionResult.NoMatch(matches.query))
        CommandMatches.NotRequested -> ProjectResolution.Result(CommandExecutionResult.NeedsProject(draft))
    }

    private sealed class ProjectResolution {
        data class Found(val value: ProjectCandidate) : ProjectResolution()
        data class Result(val value: CommandExecutionResult) : ProjectResolution()
    }
}
