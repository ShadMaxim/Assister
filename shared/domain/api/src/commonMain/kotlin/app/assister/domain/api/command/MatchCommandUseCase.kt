package app.assister.domain.api.command

import app.assister.domain.api.model.ProjectId

fun interface MatchCommandUseCase {
    suspend operator fun invoke(draft: CommandDraft, activeProjectId: ProjectId?): MatchedCommand
}
