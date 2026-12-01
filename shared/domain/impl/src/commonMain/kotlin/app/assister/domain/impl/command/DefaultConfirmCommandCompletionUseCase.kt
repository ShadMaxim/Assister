package app.assister.domain.impl.command

import app.assister.domain.api.command.CommandCompletionResult
import app.assister.domain.api.command.ConfirmCommandCompletionUseCase
import app.assister.domain.api.model.CardId
import app.assister.domain.api.usecase.SetCardDoneUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DefaultConfirmCommandCompletionUseCase(
    private val setCardDone: SetCardDoneUseCase,
) : ConfirmCommandCompletionUseCase {
    override suspend fun invoke(cardId: CardId, isDone: Boolean): CommandCompletionResult =
        setCardDone.withUndo(cardId, isDone)?.let { CommandCompletionResult.Applied(cardId, it.undoId) }
            ?: CommandCompletionResult.CandidateUnavailable
}
