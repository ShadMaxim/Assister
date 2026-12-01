package app.assister.inbox.impl.store

import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.InboxCard
import app.assister.domain.api.model.InboxColumn
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.UndoAction
import com.arkivanov.mvikotlin.core.store.Store

interface InboxStore : Store<InboxStore.Intent, InboxStore.State, Nothing> {
    sealed interface Intent {
        data class EditDraft(val text: String) : Intent
        data object Submit : Intent
        data class SetDone(val cardId: CardId, val isDone: Boolean) : Intent
        data object Retry : Intent
        data class MoveSelection(val offset: Int) : Intent
        data class SelectCard(val cardId: CardId) : Intent
        data class OpenTriage(val cardId: CardId?) : Intent
        data object CancelTriage : Intent
        data class ChooseProject(val id: ProjectId) : Intent
        data class ChooseProjectByNumber(val number: Int) : Intent
        data class ChooseColumn(val id: ColumnId) : Intent
        data class EditDeadline(val text: String) : Intent
        data object KeepInInbox : Intent
        data object MoveToProject : Intent
        data object RetryDestinations : Intent
        data class UndoMove(val id: Long) : Intent
    }

    data class State(
        val draft: String = "",
        val adding: Boolean = false,
        val addFailed: Boolean = false,
        val loading: Boolean = true,
        val loadFailed: Boolean = false,
        val cards: List<InboxCard>? = null,
        val weekNumber: Int? = null,
        val savingStatuses: Set<CardId> = emptySet(),
        val failedStatuses: Set<CardId> = emptySet(),
        val selectedCardId: CardId? = null,
        val pendingSelectedCardId: CardId? = null,
        val triage: Triage? = null,
        val undoNotice: UndoAction? = null,
        val undoBusy: Boolean = false,
        val undoError: String? = null,
    ) {
        val orderedCards: List<InboxCard>
            get() = cards.orEmpty().sortedBy { it.isDone }

        companion object { val Initial = State() }
    }

    data class Triage(
        val cardId: CardId,
        val projects: List<Project>? = null,
        val columns: List<InboxColumn>? = null,
        val projectId: ProjectId? = null,
        val columnId: ColumnId? = null,
        val projectsFailed: Boolean = false,
        val columnsFailed: Boolean = false,
        val deadlineDraft: String? = null,
        val deadlineInvalid: Boolean = false,
        val saving: Boolean = false,
        val error: String? = null,
    ) {
        val project: Project? get() = projects?.firstOrNull { it.id == projectId }
        val column: InboxColumn? get() = columns?.firstOrNull { it.id == columnId }
        val canMove: Boolean get() = project != null && column != null && !projectsFailed && !columnsFailed && !saving
    }
}
