package app.assister.inbox.api

import app.assister.core.render.Renderer
import androidx.compose.runtime.Immutable
import app.assister.board.api.ProjectItem
import app.assister.board.api.UndoNoticeItem
import com.arkivanov.decompose.ComponentContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow

interface InboxComponent {
    val uiState: StateFlow<InboxUiState>

    fun onIntent(intent: InboxIntent)

    fun interface Factory {
        /** [onShowArchive] открывает архив «Входящих» через корень навигации. */
        operator fun invoke(componentContext: ComponentContext, onShowArchive: () -> Unit): InboxComponent
    }
}

sealed interface InboxIntent {
    data object ShowArchive : InboxIntent

    /** Системное «назад» на телефоне: отменяет разбор карточки, если он не сохраняется. */
    data object Back : InboxIntent
    data class EditDraft(val text: String) : InboxIntent
    data object Submit : InboxIntent
    data class SetDone(val cardId: String, val isDone: Boolean) : InboxIntent
    data object Retry : InboxIntent
    data class MoveSelection(val offset: Int) : InboxIntent
    data class SelectCard(val cardId: String) : InboxIntent
    data class OpenTriage(val cardId: String? = null) : InboxIntent
    data object CancelTriage : InboxIntent
    data class ChooseProject(val projectId: String) : InboxIntent
    data class ChooseProjectByNumber(val number: Int) : InboxIntent
    data class ChooseColumn(val columnId: String) : InboxIntent
    data class EditDeadline(val text: String) : InboxIntent
    data object KeepInInbox : InboxIntent
    data object MoveToProject : InboxIntent
    data object RetryDestinations : InboxIntent
    data class UndoMove(val id: Long) : InboxIntent
}

@Immutable
data class InboxUiState(
    val draft: String = "",
    val adding: Boolean = false,
    val addFailed: Boolean = false,
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val cards: ImmutableList<InboxCardItem> = persistentListOf(),
    val openCount: Int? = null,
    val doneCount: Int = 0,
    val weekNumber: Int? = null,
    val selectedCardId: String? = null,
    val triage: InboxTriageItem? = null,
    val undoNotice: UndoNoticeItem? = null,
)

@Immutable
data class InboxCardItem(
    val id: String,
    val title: String,
    val metadata: String,
    val isDone: Boolean,
    val statusSaving: Boolean = false,
    val statusFailed: Boolean = false,
)

@Immutable
data class InboxTriageItem(
    val cardId: String,
    val cardTitle: String,
    val source: String,
    val deadline: String,
    val deadlineInvalid: Boolean,
    val projects: ImmutableList<ProjectItem>,
    val columns: ImmutableList<InboxColumnItem>,
    val projectSelected: Boolean,
    val destinationsLoading: Boolean,
    val destinationsFailed: Boolean,
    val saving: Boolean,
    val canMove: Boolean,
    val error: String?,
)

@Immutable
data class InboxColumnItem(val id: String, val title: String, val selected: Boolean)

/** «Входящие». */
interface InboxUi : Renderer<InboxComponent>
