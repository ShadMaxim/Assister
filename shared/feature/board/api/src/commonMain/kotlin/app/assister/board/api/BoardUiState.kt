package app.assister.board.api

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.persistentListOf

@Immutable
sealed interface BoardUiState {
    data object Loading : BoardUiState

    data object ProjectsError : BoardUiState

    /** [board] пуст, пока у пользователя нет ни одного проекта. */
    @Immutable
    data class Content(
        val weekLabel: String,
        val projects: ImmutableList<ProjectItem>,
        val board: BoardItem?,
        val projectDialogOpen: Boolean = false,
        val isCreatingProject: Boolean = false,
        val projectCreationError: Boolean = false,
        val currentWeekDates: String = "",
        val nextWeekDates: String = "",
        val projectsError: Boolean = false,
        val boardLoading: Boolean = false,
        val boardError: Boolean = false,
        val renamingColumnIds: ImmutableSet<String> = persistentSetOf(),
        val renameFailedColumnIds: ImmutableSet<String> = persistentSetOf(),
        val deletingColumnIds: ImmutableSet<String> = persistentSetOf(),
        val deleteFailedColumnIds: ImmutableSet<String> = persistentSetOf(),
        val movingColumnIds: ImmutableSet<String> = persistentSetOf(),
        val moveFailedColumnIds: ImmutableSet<String> = persistentSetOf(),
        val movingCardIds: ImmutableSet<String> = persistentSetOf(),
        val moveFailedCardIds: ImmutableSet<String> = persistentSetOf(),
        val hideCompleted: Boolean = false,
        val filterBusy: Boolean = false,
        val filterError: Boolean = false,
        val selectedCard: CardDetailsItem? = null,
        val undoNotice: UndoNoticeItem? = null,
        val weekSummary: WeekSummaryItem? = null,
        val timeUntilClose: String = "",
    ) : BoardUiState
}

enum class WeekSummaryStatus { Local, Pending, Confirmed }

@Immutable
data class WeekSummaryItem(
    val weekStart: String,
    val dates: String,
    val archived: Int,
    val carried: Int,
    val raised: Int,
    val dismissing: Boolean = false,
    val dismissFailed: Boolean = false,
    val projects: ImmutableList<WeekSummaryProjectItem> = persistentListOf(),
    val mostCarried: ImmutableList<WeekSummaryCardItem> = persistentListOf(),
    val status: WeekSummaryStatus = WeekSummaryStatus.Local,
)

@Immutable
data class WeekSummaryProjectItem(val name: String, val color: ProjectColor, val archived: Int, val carried: Int, val raised: Int, val projectId: String = "")

@Immutable
data class WeekSummaryCardItem(val title: String, val projectName: String, val carryCount: Int)

/** Уведомление о последнем обратимом действии: [destination] — «Проект · Колонка» для перемещения и добавления. */
@Immutable
data class UndoNoticeItem(
    val id: Long,
    val message: String,
    val destination: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

enum class ProjectColor { Green, Blue, Yellow, Pink, Violet, Teal }

@Immutable
data class ProjectItem(
    val id: String,
    val name: String,
    val isSelected: Boolean,
    val color: ProjectColor = ProjectColor.Green,
    val isPinned: Boolean = false,
    val progressDone: Int? = null,
    val progressTotal: Int? = null,
)

@Immutable
data class CardDetailsItem(
    val id: String,
    val title: String,
    val projectName: String,
    val columnName: String,
    val isDone: Boolean,
    val columnId: String = "",
    val deadline: String? = null,
    val isOverdue: Boolean = false,
    val deadlineSaving: Boolean = false,
    val deadlineError: Boolean = false,
    val description: String = "",
    val titleSaving: Boolean = false,
    val titleError: Boolean = false,
    val descriptionSaving: Boolean = false,
    val descriptionError: Boolean = false,
    val checklist: ImmutableList<ChecklistEntry> = persistentListOf(),
    val checklistAdding: Boolean = false,
    val checklistAddError: Boolean = false,
    val checklistAddVersion: Int = 0,
    val labels: ImmutableList<LabelOption> = persistentListOf(),
    val labelsBusy: Boolean = false,
    val labelsError: Boolean = false,
    val labelsVersion: Int = 0,
    val links: ImmutableList<CardLinkEntry> = persistentListOf(),
    val linkAdding: Boolean = false,
    val linkAddError: Boolean = false,
    val linkAddVersion: Int = 0,
    val comments: ImmutableList<CardCommentItem> = persistentListOf(),
    val commentAdding: Boolean = false,
    val commentError: Boolean = false,
    val commentVersion: Int = 0,
    val statusSaving: Boolean = false,
    val statusError: Boolean = false,
    val deleting: Boolean = false,
    val deleteError: Boolean = false,
    /** Хронология: комментарии и события карточки, от старых к новым. */
    val timeline: ImmutableList<CardTimelineItem> = persistentListOf(),
)

/** Запись хронологии; [isComment] — комментарий, иначе событие журнала. */
@Immutable
data class CardTimelineItem(val id: String, val text: String, val source: String, val date: String, val isComment: Boolean)

@Immutable
data class CardCommentItem(val id: String, val text: String, val author: String, val date: String)

@Immutable
data class CardLinkEntry(val id: String, val title: String, val url: String, val busy: Boolean = false, val error: Boolean = false)

@Immutable
data class LabelOption(val id: String, val name: String, val assigned: Boolean)

@Immutable
data class ChecklistEntry(val id: String, val title: String, val isDone: Boolean, val busy: Boolean = false, val error: Boolean = false)

@Immutable
data class BoardItem(
    val projectName: String,
    /** Выполнено из текущей недели, например «3/7». */
    val progressLabel: String,
    val columns: ImmutableList<ColumnItem>,
    val projectId: String = "",
)

@Immutable
data class ColumnItem(
    val id: String,
    val title: String,
    val counter: String,
    /** Доля выполненного — только у текущей недели. */
    val progress: Float?,
    val cards: ImmutableList<CardItem>,
    val isCustom: Boolean = false,
    val allCards: ImmutableList<CardItem> = cards,
)

@Immutable
data class CardItem(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val deadline: String? = null,
    val isOverdue: Boolean = false,
    val checklistDone: Int = 0,
    val checklistTotal: Int = 0,
    val commentCount: Int = 0,
    val statusSaving: Boolean = false,
    val statusError: Boolean = false,
    val carryCount: Int = 0,
)
