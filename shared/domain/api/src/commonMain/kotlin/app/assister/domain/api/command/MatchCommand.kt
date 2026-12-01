package app.assister.domain.api.command

import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ProjectId

/** Точное совпадение отделено от сопоставления по словоформам и произношению. */
enum class CommandMatchRank { Exact, Normalized }

data class ProjectCandidate(val id: ProjectId, val name: String, val rank: CommandMatchRank)
data class ColumnCandidate(val id: ColumnId, val projectId: ProjectId, val title: String, val rank: CommandMatchRank)
data class CardCandidate(
    val id: CardId,
    val title: String,
    val projectId: ProjectId?,
    val projectName: String?,
    val columnId: ColumnId?,
    val columnTitle: String?,
    val rank: CommandMatchRank,
)

sealed interface CommandMatches<out T> {
    data object NotRequested : CommandMatches<Nothing>
    data class Found<T>(val candidates: List<T>) : CommandMatches<T>
    data class NoMatch(val query: String) : CommandMatches<Nothing>
}

data class MatchedCommand(
    val draft: CommandDraft,
    val projects: CommandMatches<ProjectCandidate>,
    val columns: CommandMatches<ColumnCandidate>,
    val cards: CommandMatches<CardCandidate>,
)

