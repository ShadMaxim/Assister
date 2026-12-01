package app.assister.domain.api.command

import app.assister.domain.api.model.CardId

sealed interface CommandCompletionResult {
    data class Applied(val cardId: CardId, val undoId: Long?) : CommandCompletionResult
    data object CandidateUnavailable : CommandCompletionResult
}

/** Применяет отметку только к явно выбранному кандидату. */
fun interface ConfirmCommandCompletionUseCase {
    suspend operator fun invoke(cardId: CardId, isDone: Boolean): CommandCompletionResult
}
