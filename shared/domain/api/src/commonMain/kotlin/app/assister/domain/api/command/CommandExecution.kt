package app.assister.domain.api.command

import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ProjectId
import kotlinx.datetime.LocalDate

/** Вход общего выполнения после синтаксического разбора. */
data class CommandExecutionRequest(
    val draft: CommandDraft,
    val activeProjectId: ProjectId?,
    val source: CardSource,
)

sealed interface CommandExecutionResult {
    data class CardCreated(
        val cardId: CardId,
        val projectName: String?,
        val columnName: String?,
        val deadline: LocalDate?,
        val undoId: Long,
    ) : CommandExecutionResult

    data class ProjectCreated(val projectId: ProjectId, val name: String) : CommandExecutionResult
    data class ProjectExists(val name: String) : CommandExecutionResult
    data class ColumnCreated(val projectId: ProjectId, val projectName: String, val columnName: String) : CommandExecutionResult
    data class NeedsProject(val draft: CommandDraft) : CommandExecutionResult
    data class NeedsProjectSelection(val candidates: List<ProjectCandidate>) : CommandExecutionResult
    data class NeedsColumnSelection(val candidates: List<ColumnCandidate>) : CommandExecutionResult
    data class NeedsDeadlineSelection(val options: List<LocalDate>) : CommandExecutionResult
    data class NoMatch(val query: String) : CommandExecutionResult
    data class InvalidDeadline(val expression: String) : CommandExecutionResult
    data class RequiresConfirmation(val candidates: List<CardCandidate>) : CommandExecutionResult
}

data class CommandCardCreation(
    val id: CardId,
    val undoId: Long,
)
