package app.assister.domain.impl.command

import app.assister.domain.api.command.CommandCompletionResult
import app.assister.domain.api.model.CardChange
import app.assister.domain.api.model.CardId
import app.assister.domain.api.usecase.SetCardDoneUseCase
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ConfirmCommandCompletionTest {
    @Test fun changesOnlySelectedAvailableCandidate() = runBlocking {
        var changed: CardId? = null
        val useCase = DefaultConfirmCommandCompletionUseCase(object : SetCardDoneUseCase {
            override suspend fun invoke(cardId: CardId, isDone: Boolean): Boolean = true
            override suspend fun withUndo(cardId: CardId, isDone: Boolean) = CardChange(7L).also { changed = cardId }
        })
        assertEquals(CommandCompletionResult.Applied(CardId("second"), 7L), useCase(CardId("second"), true))
        assertEquals(CardId("second"), changed)
    }

    @Test fun disappearedCandidateDoesNotChangeAnotherCard() = runBlocking {
        val useCase = DefaultConfirmCommandCompletionUseCase(object : SetCardDoneUseCase {
            override suspend fun invoke(cardId: CardId, isDone: Boolean): Boolean = false
            override suspend fun withUndo(cardId: CardId, isDone: Boolean): CardChange? = null
        })
        assertIs<CommandCompletionResult.CandidateUnavailable>(useCase(CardId("removed"), true))
        Unit
    }
}
