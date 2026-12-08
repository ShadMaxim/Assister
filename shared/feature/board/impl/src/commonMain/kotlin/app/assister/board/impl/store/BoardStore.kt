package app.assister.board.impl.store

import app.assister.board.impl.store.BoardStore.Intent
import app.assister.board.impl.store.BoardStore.State
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.UndoAction
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardLinkId
import app.assister.domain.api.model.LabelId
import app.assister.domain.api.model.ChecklistItemId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.model.week.PendingWeekSummary
import com.arkivanov.mvikotlin.core.store.Store
import kotlinx.datetime.LocalDate

interface BoardStore : Store<Intent, State, Nothing> {

    sealed interface Intent {
        data class OpenCard(val cardId: CardId) : Intent

        /** Выбрать проект и открыть его карточку, когда доска загрузится («Моя неделя»). */
        data class OpenProjectCard(val projectId: ProjectId, val cardId: CardId) : Intent

        data object CloseCard : Intent

        data class Undo(val id: Long) : Intent
        data class DismissUndo(val id: Long) : Intent
        data class DismissWeekSummary(val weekStart: LocalDate) : Intent

        data class SetHideCompleted(val value: Boolean) : Intent

        data object RetryFilter : Intent

        data object RetryProjects : Intent

        data object RetryBoard : Intent

        data class SelectProject(val projectId: ProjectId) : Intent

        data object ObserveProjectProgress : Intent

        data object OpenProjectDialog : Intent

        data object CloseProjectDialog : Intent

        data class CreateProject(val name: String, val color: ProjectColor = ProjectColor.Green, val isPinned: Boolean = false) : Intent

        data class ArchiveProject(val projectId: ProjectId) : Intent

        data class SetProjectColor(val projectId: ProjectId, val color: ProjectColor) : Intent

        data class SetProjectPinned(val projectId: ProjectId, val isPinned: Boolean) : Intent

        data class MoveCard(val cardId: CardId, val targetColumnId: ColumnId, val beforeCardId: CardId?) : Intent

        data class MoveColumn(val columnId: ColumnId, val beforeColumnId: ColumnId?) : Intent

        data class DeleteColumn(val columnId: ColumnId) : Intent

        data class RenameColumn(val columnId: ColumnId, val title: String) : Intent

        data class AddColumn(val title: String) : Intent

        data class AddCard(val columnId: ColumnId, val title: String) : Intent

        data class AddCardComment(val cardId: CardId, val text: String) : Intent
        data class AddCardLink(val cardId: CardId, val title: String, val url: String) : Intent
        data class EditCardLink(val id: CardLinkId, val title: String, val url: String) : Intent
        data class DeleteCardLink(val id: CardLinkId) : Intent
        data class CreateAndAssignLabel(val cardId: CardId, val name: String) : Intent
        data class SetLabelAssigned(val cardId: CardId, val labelId: LabelId, val assigned: Boolean) : Intent
        data class AddChecklistItem(val cardId: CardId, val title: String) : Intent
        data class RenameChecklistItem(val id: ChecklistItemId, val title: String) : Intent
        data class SetChecklistItemDone(val id: ChecklistItemId, val isDone: Boolean) : Intent
        data class DeleteChecklistItem(val id: ChecklistItemId) : Intent
        data class SetCardTitle(val cardId: CardId, val title: String) : Intent
        data class SetCardDescription(val cardId: CardId, val description: String) : Intent

        data class SetCardDeadline(val cardId: CardId, val deadline: String?) : Intent

        data class DeleteCard(val cardId: CardId) : Intent

        data class SetCardDone(val cardId: CardId, val isDone: Boolean) : Intent
    }

    /** [projects] равен `null`, пока список проектов не загружен. */
    data class State(
        val week: WeekPeriod?,
        val projects: List<Project>?,
        val selectedProjectId: ProjectId?,
        val board: Board?,
        val observingProjectProgress: Boolean = false,
        val projectBoards: Map<ProjectId, Board> = emptyMap(),
        val projectDialogOpen: Boolean = false,
        val isCreatingProject: Boolean = false,
        val projectCreationError: Boolean = false,
        val projectsLoading: Boolean = true,
        val projectsError: Boolean = false,
        val boardLoading: Boolean = false,
        val boardError: Boolean = false,
        val renamingColumns: Set<ColumnId> = emptySet(),
        val renameFailures: Set<ColumnId> = emptySet(),
        val deletingColumns: Set<ColumnId> = emptySet(),
        val deleteFailures: Set<ColumnId> = emptySet(),
        val movingColumns: Set<ColumnId> = emptySet(),
        val moveFailures: Set<ColumnId> = emptySet(),
        val movingCards: Set<CardId> = emptySet(),
        val cardMoveFailures: Set<CardId> = emptySet(),
        val hideCompleted: Boolean = false,
        val filterLoading: Boolean = true,
        val filterSaving: Boolean = false,
        val filterError: Boolean = false,
        val filterReadError: Boolean = false,
        val selectedCardId: CardId? = null,
        val today: LocalDate? = null,
        val nowLocal: kotlinx.datetime.LocalDateTime? = null,
        val nowInstant: kotlin.time.Instant? = null,
        val undoNotice: UndoAction? = null,
        val weekSummary: PendingWeekSummary? = null,
        val dismissingWeekSummary: Boolean = false,
        val weekSummaryDismissFailed: Boolean = false,
        val undoBusy: Boolean = false,
        val undoError: String? = null,
        val deletingCards: Set<CardId> = emptySet(),
        val cardDeleteFailures: Set<CardId> = emptySet(),
        val savingStatuses: Set<CardId> = emptySet(),
        val statusFailures: Set<CardId> = emptySet(),
        val addingComments: Set<CardId> = emptySet(),
        val commentFailures: Set<CardId> = emptySet(),
        val commentVersions: Map<CardId, Int> = emptyMap(),
        val addingLinks: Set<CardId> = emptySet(),
        val linkAddFailures: Set<CardId> = emptySet(),
        val linkAddVersions: Map<CardId, Int> = emptyMap(),
        val updatingLinks: Set<CardLinkId> = emptySet(),
        val linkFailures: Set<CardLinkId> = emptySet(),
        val savingLabels: Set<CardId> = emptySet(),
        val labelFailures: Set<CardId> = emptySet(),
        val labelVersions: Map<CardId, Int> = emptyMap(),
        val addingChecklist: Set<CardId> = emptySet(),
        val checklistAddFailures: Set<CardId> = emptySet(),
        val checklistAddVersions: Map<CardId, Int> = emptyMap(),
        val updatingChecklist: Set<ChecklistItemId> = emptySet(),
        val checklistFailures: Set<ChecklistItemId> = emptySet(),
        val savingTitles: Set<CardId> = emptySet(),
        val titleFailures: Set<CardId> = emptySet(),
        val savingDescriptions: Set<CardId> = emptySet(),
        val descriptionFailures: Set<CardId> = emptySet(),
        val savingDeadlines: Set<CardId> = emptySet(),
        val deadlineFailures: Set<CardId> = emptySet(),
        val timeUntilClose: kotlin.time.Duration? = null,
    ) {
        companion object {
            val Initial = State(
                week = null,
                projects = null,
                selectedProjectId = null,
                board = null,
            )
        }
    }
}
