package app.assister.board.impl.store

import app.assister.board.impl.store.BoardStore.Intent
import app.assister.board.impl.store.BoardStore.State
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.core.time.parseIsoCardDeadline
import app.assister.domain.api.usecase.SetCardDeadlineUseCase
import app.assister.domain.api.usecase.SetCardTitleUseCase
import app.assister.domain.api.usecase.SetCardDescriptionUseCase
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.UndoAction
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.usecase.ObserveLatestUndoUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.domain.api.usecase.AddCardCommentUseCase
import app.assister.domain.api.model.CardLinkId
import app.assister.domain.api.usecase.AddCardLinkUseCase
import app.assister.domain.api.usecase.EditCardLinkUseCase
import app.assister.domain.api.usecase.DeleteCardLinkUseCase
import app.assister.domain.api.usecase.CreateAndAssignLabelUseCase
import app.assister.domain.api.usecase.SetLabelAssignedUseCase
import app.assister.domain.api.model.ChecklistItemId
import app.assister.domain.api.usecase.AddChecklistItemUseCase
import app.assister.domain.api.usecase.RenameChecklistItemUseCase
import app.assister.domain.api.usecase.SetChecklistItemDoneUseCase
import app.assister.domain.api.usecase.DeleteChecklistItemUseCase
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.usecase.ArchiveProjectUseCase
import app.assister.domain.api.usecase.ObserveHideCompletedUseCase
import app.assister.domain.api.usecase.SetHideCompletedUseCase
import app.assister.domain.api.usecase.MoveCardUseCase
import app.assister.domain.api.usecase.MoveCustomColumnUseCase
import app.assister.domain.api.usecase.DeleteCustomColumnUseCase
import app.assister.domain.api.usecase.RenameColumnUseCase
import app.assister.domain.api.usecase.AddCardUseCase
import app.assister.domain.api.usecase.AddColumnUseCase
import app.assister.domain.api.usecase.CreateProjectUseCase
import app.assister.domain.api.usecase.DismissWeekSummaryUseCase
import app.assister.domain.api.usecase.ObserveCurrentWeekUseCase
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.usecase.ObservePendingWeekSummaryUseCase
import app.assister.domain.api.model.week.PendingWeekSummary
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.api.usecase.DeleteCardUseCase
import app.assister.domain.api.usecase.SetProjectColorUseCase
import app.assister.domain.api.usecase.SetProjectPinnedUseCase
import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch

@Inject
class BoardStoreFactory(
    private val storeFactory: StoreFactory,
    private val clock: Clock,
    private val timeZoneProvider: AccountTimeZoneProvider,
    private val setCardDeadline: SetCardDeadlineUseCase,
    private val setCardTitle: SetCardTitleUseCase,
    private val addChecklistItem: AddChecklistItemUseCase,
    private val createAndAssignLabel: CreateAndAssignLabelUseCase,
    private val addCardLink: AddCardLinkUseCase,
    private val addCardComment: AddCardCommentUseCase,
    private val editCardLink: EditCardLinkUseCase,
    private val deleteCardLink: DeleteCardLinkUseCase,
    private val setLabelAssigned: SetLabelAssignedUseCase,
    private val renameChecklistItem: RenameChecklistItemUseCase,
    private val setChecklistItemDone: SetChecklistItemDoneUseCase,
    private val deleteChecklistItem: DeleteChecklistItemUseCase,
    private val setCardDescription: SetCardDescriptionUseCase,
    private val dispatchers: AppDispatchers,
    private val observeCurrentWeek: ObserveCurrentWeekUseCase,
    private val observePendingWeekSummary: ObservePendingWeekSummaryUseCase,
    private val dismissWeekSummary: DismissWeekSummaryUseCase,
    private val observeProjects: ObserveProjectsUseCase,
    private val observeHideCompleted: ObserveHideCompletedUseCase,
    private val setHideCompleted: SetHideCompletedUseCase,
    private val observeBoard: ObserveBoardUseCase,
    private val createProject: CreateProjectUseCase,
    private val archiveProject: ArchiveProjectUseCase,
    private val addColumn: AddColumnUseCase,
    private val renameColumn: RenameColumnUseCase,
    private val deleteColumn: DeleteCustomColumnUseCase,
    private val moveColumn: MoveCustomColumnUseCase,
    private val moveCard: MoveCardUseCase,
    private val addCard: AddCardUseCase,
    private val setCardDone: SetCardDoneUseCase,
    private val deleteCard: DeleteCardUseCase,
    private val observeLatestUndo: ObserveLatestUndoUseCase,
    private val undoAction: UndoActionUseCase,
    private val setProjectColor: SetProjectColorUseCase,
    private val setProjectPinned: SetProjectPinnedUseCase,
) {

    fun create(): BoardStore = object :
        BoardStore,
        Store<Intent, State, Nothing> by storeFactory.create(
            name = "BoardStore",
            initialState = State.Initial,
            bootstrapper = SimpleBootstrapper(Action.Start),
            executorFactory = ::ExecutorImpl,
            reducer = ReducerImpl,
        ) {}

    private sealed interface Action {
        data object Start : Action
    }

    private sealed interface Message {
        data class UndoAvailable(val action: UndoAction) : Message
        data class UndoDismissed(val id: Long) : Message
        data class UndoStarted(val id: Long) : Message
        data class UndoFinished(val id: Long, val error: String?) : Message
        data class CardSelected(val id: CardId?) : Message
        data class TodayChanged(val date: kotlinx.datetime.LocalDateTime, val now: kotlin.time.Instant) : Message
        data class CardDeleteStarted(val id: CardId) : Message
        data class CardDeleteFinished(val id: CardId, val success: Boolean) : Message
        data class StatusStarted(val id: CardId) : Message
        data class StatusFinished(val id: CardId, val success: Boolean) : Message
        data class CommentStarted(val id: CardId) : Message
        data class CommentFinished(val id: CardId, val success: Boolean) : Message
        data class LinkAddStarted(val id: CardId) : Message
        data class LinkAddFinished(val id: CardId, val success: Boolean) : Message
        data class LinkStarted(val id: CardLinkId) : Message
        data class LinkFinished(val id: CardLinkId, val success: Boolean) : Message
        data class LabelStarted(val id: CardId) : Message
        data class LabelFinished(val id: CardId, val success: Boolean) : Message
        data class ChecklistAddStarted(val id: CardId) : Message
        data class ChecklistAddFinished(val id: CardId, val success: Boolean) : Message
        data class ChecklistStarted(val id: ChecklistItemId) : Message
        data class ChecklistFinished(val id: ChecklistItemId, val success: Boolean) : Message
        data class TitleStarted(val id: CardId) : Message
        data class TitleFinished(val id: CardId, val success: Boolean) : Message
        data class DescriptionStarted(val id: CardId) : Message
        data class DescriptionFinished(val id: CardId, val success: Boolean) : Message
        data class DeadlineStarted(val id: CardId) : Message
        data class DeadlineFinished(val id: CardId, val success: Boolean) : Message

        data class WeekLoaded(val week: CurrentWeekState) : Message
        data class WeekSummaryLoaded(val summary: PendingWeekSummary?) : Message
        data object WeekSummaryDismissStarted : Message
        data class WeekSummaryDismissFailed(val weekStart: LocalDate) : Message

        data object FilterReading : Message
        data class FilterLoaded(val value: Boolean) : Message
        data object FilterSaving : Message
        data class FilterSaved(val value: Boolean) : Message
        data object FilterReadFailed : Message
        data object FilterWriteFailed : Message
        data object ProjectsReading : Message
        data object ProjectsFailed : Message
        data object BoardReading : Message
        data object BoardFailed : Message
        data class CardMoveStarted(val id: CardId) : Message
        data class CardMoveFinished(val id: CardId, val success: Boolean) : Message
        data class MoveStarted(val id: ColumnId) : Message
        data class MoveFinished(val id: ColumnId, val success: Boolean) : Message
        data class DeleteStarted(val id: ColumnId) : Message
        data class DeleteFinished(val id: ColumnId, val success: Boolean) : Message
        data class RenameStarted(val id: ColumnId) : Message
        data class RenameFinished(val id: ColumnId, val success: Boolean) : Message

        data class ProjectsLoaded(val projects: List<Project>) : Message

        data object ProjectProgressStarted : Message

        data class ProjectBoardLoaded(val id: ProjectId, val board: Board?) : Message

        data class ProjectSelected(val projectId: ProjectId?) : Message

        data class BoardLoaded(val board: Board?) : Message

        data class ProjectDialogChanged(val open: Boolean) : Message

        data object ProjectCreationStarted : Message

        data object ProjectCreationSucceeded : Message

        data object ProjectCreationFailed : Message
    }

    private inner class ExecutorImpl : CoroutineExecutor<Intent, Action, State, Message, Nothing>(dispatchers.main + kotlinx.coroutines.SupervisorJob(dispatchers.profileJob)) {

        /** Подписка на доску выбранного проекта; заменяется при смене проекта. */
        private var boardSubscription: Job? = null
        private var projectsSubscription: Job? = null
        private val projectBoardSubscriptions = mutableMapOf<ProjectId, Job>()
        private var filterSubscription: Job? = null

        override fun executeAction(action: Action) {
            when (action) {
                Action.Start -> start()
            }
        }

        override fun executeIntent(intent: Intent) {
            when (intent) {
                is Intent.OpenCard -> if (state().board?.columns?.any { column -> column.cards.any { it.id == intent.cardId } } == true) {
                    dispatch(Message.CardSelected(intent.cardId))
                }
                is Intent.OpenProjectCard -> {
                    pendingCard = intent.cardId
                    if (intent.projectId != state().selectedProjectId) select(intent.projectId) else openPendingCard()
                }
                Intent.CloseCard -> dispatch(Message.CardSelected(null))
                is Intent.DismissWeekSummary -> dismissSummary(intent.weekStart)
                is Intent.DismissUndo -> if (!state().undoBusy) dispatch(Message.UndoDismissed(intent.id))
                is Intent.Undo -> if (!state().undoBusy && state().undoNotice?.id == intent.id) {
                    dispatch(Message.UndoStarted(intent.id))
                    scope.launch {
                        val error = try {
                            when (val result = undoAction(intent.id)) {
                                UndoResult.Applied, UndoResult.AlreadyUndone -> null
                                is UndoResult.Conflict -> result.reason
                                is UndoResult.Unavailable -> result.reason
                            }
                        } catch (error: CancellationException) { throw error }
                        catch (_: Exception) { "Не удалось отменить действие. Попробуйте ещё раз." }
                        dispatch(Message.UndoFinished(intent.id, error))
                    }
                }
                Intent.RetryFilter -> if (state().filterError && !state().filterSaving) subscribeFilter()
                is Intent.SetHideCompleted -> if (!state().filterLoading && !state().filterSaving && !state().filterReadError) {
                    dispatch(Message.FilterSaving)
                    scope.launch {
                        try { setHideCompleted(intent.value); dispatch(Message.FilterSaved(intent.value)) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.FilterWriteFailed) }
                    }
                }
                Intent.RetryProjects -> if (state().projectsError) subscribeProjects()
                Intent.RetryBoard -> if (state().boardError) state().selectedProjectId?.let(::subscribeBoard)
                is Intent.SelectProject -> if (intent.projectId != state().selectedProjectId) select(intent.projectId)
                Intent.ObserveProjectProgress -> if (!state().observingProjectProgress) { dispatch(Message.ProjectProgressStarted); subscribeProjectBoards(state().projects.orEmpty()) }
                Intent.OpenProjectDialog -> dispatch(Message.ProjectDialogChanged(true))
                Intent.CloseProjectDialog -> if (!state().isCreatingProject) dispatch(Message.ProjectDialogChanged(false))
                is Intent.CreateProject -> if (!state().isCreatingProject && intent.name.isNotBlank()) {
                    dispatch(Message.ProjectCreationStarted)
                    scope.launch {
                        try {
                            val projectId = createProject(intent.name, intent.color, intent.isPinned)
                            select(projectId)
                            dispatch(Message.ProjectCreationSucceeded)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            dispatch(Message.ProjectCreationFailed)
                        }
                    }
                }
                is Intent.ArchiveProject -> scope.launch { archiveProject(intent.projectId) }
                is Intent.SetProjectColor -> scope.launch { setProjectColor(intent.projectId, intent.color) }
                is Intent.SetProjectPinned -> scope.launch { setProjectPinned(intent.projectId, intent.isPinned) }
                is Intent.MoveCard -> if (intent.cardId !in state().movingCards) {
                    dispatch(Message.CardMoveStarted(intent.cardId))
                    scope.launch {
                        try { dispatch(Message.CardMoveFinished(intent.cardId, moveCard(intent.cardId, intent.targetColumnId, intent.beforeCardId))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.CardMoveFinished(intent.cardId, false)) }
                    }
                }
                is Intent.MoveColumn -> if (intent.columnId !in state().movingColumns) {
                    dispatch(Message.MoveStarted(intent.columnId))
                    scope.launch {
                        try { dispatch(Message.MoveFinished(intent.columnId, moveColumn(intent.columnId, intent.beforeColumnId))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.MoveFinished(intent.columnId, false)) }
                    }
                }
                is Intent.DeleteColumn -> if (intent.columnId !in state().deletingColumns) {
                    dispatch(Message.DeleteStarted(intent.columnId))
                    scope.launch {
                        try { dispatch(Message.DeleteFinished(intent.columnId, deleteColumn(intent.columnId))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.DeleteFinished(intent.columnId, false)) }
                    }
                }
                is Intent.RenameColumn -> if (intent.title.isNotBlank() && intent.columnId !in state().renamingColumns) {
                    dispatch(Message.RenameStarted(intent.columnId))
                    scope.launch {
                        try { dispatch(Message.RenameFinished(intent.columnId, renameColumn(intent.columnId, intent.title))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.RenameFinished(intent.columnId, false)) }
                    }
                }
                is Intent.AddColumn -> state().selectedProjectId?.let { projectId ->
                    scope.launch { addColumn(projectId, intent.title) }
                }
                is Intent.AddCard -> scope.launch { addCard(intent.columnId, intent.title) }
                is Intent.AddCardComment -> if (intent.cardId !in state().addingComments && intent.text.isNotBlank()) {
                    dispatch(Message.CommentStarted(intent.cardId))
                    scope.launch {
                        try { dispatch(Message.CommentFinished(intent.cardId, addCardComment(intent.cardId, intent.text))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.CommentFinished(intent.cardId, false)) }
                    }
                }
                is Intent.AddCardLink -> if (intent.cardId !in state().addingLinks) {
                    dispatch(Message.LinkAddStarted(intent.cardId))
                    scope.launch {
                        try { dispatch(Message.LinkAddFinished(intent.cardId, addCardLink(intent.cardId, intent.title, intent.url))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.LinkAddFinished(intent.cardId, false)) }
                    }
                }
                is Intent.EditCardLink -> updateLink(intent.id) { editCardLink(intent.id, intent.title, intent.url) }
                is Intent.DeleteCardLink -> updateLink(intent.id) { deleteCardLink(intent.id) }
                is Intent.CreateAndAssignLabel -> if (intent.name.isNotBlank()) updateLabel(intent.cardId) { createAndAssignLabel(intent.cardId, intent.name) }
                is Intent.SetLabelAssigned -> updateLabel(intent.cardId) { setLabelAssigned(intent.cardId, intent.labelId, intent.assigned) }
                is Intent.AddChecklistItem -> if (intent.cardId !in state().addingChecklist && intent.title.isNotBlank()) {
                    dispatch(Message.ChecklistAddStarted(intent.cardId))
                    scope.launch {
                        try { dispatch(Message.ChecklistAddFinished(intent.cardId, addChecklistItem(intent.cardId, intent.title))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.ChecklistAddFinished(intent.cardId, false)) }
                    }
                }
                is Intent.RenameChecklistItem -> if (intent.title.isNotBlank()) updateChecklist(intent.id) { renameChecklistItem(intent.id, intent.title) }
                is Intent.SetChecklistItemDone -> updateChecklist(intent.id) { setChecklistItemDone(intent.id, intent.isDone) }
                is Intent.DeleteChecklistItem -> updateChecklist(intent.id) { deleteChecklistItem(intent.id) }
                is Intent.SetCardTitle -> if (intent.cardId !in state().savingTitles) {
                    if (intent.title.isBlank()) dispatch(Message.TitleFinished(intent.cardId, false)) else {
                        dispatch(Message.TitleStarted(intent.cardId))
                        scope.launch {
                            try { dispatch(Message.TitleFinished(intent.cardId, setCardTitle(intent.cardId, intent.title))) }
                            catch (error: CancellationException) { throw error }
                            catch (error: Exception) { dispatch(Message.TitleFinished(intent.cardId, false)) }
                        }
                    }
                }
                is Intent.SetCardDescription -> if (intent.cardId !in state().savingDescriptions) {
                    dispatch(Message.DescriptionStarted(intent.cardId))
                    scope.launch {
                        try { dispatch(Message.DescriptionFinished(intent.cardId, setCardDescription(intent.cardId, intent.description))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.DescriptionFinished(intent.cardId, false)) }
                    }
                }
                is Intent.SetCardDeadline -> if (intent.cardId !in state().savingDeadlines) {
                    val parsed = intent.deadline?.let(::parseIsoCardDeadline)
                    if (intent.deadline != null && parsed == null) {
                        dispatch(Message.DeadlineFinished(intent.cardId, false))
                    } else {
                        dispatch(Message.DeadlineStarted(intent.cardId))
                        scope.launch {
                            try { dispatch(Message.DeadlineFinished(intent.cardId, setCardDeadline.withTime(intent.cardId, parsed?.date, parsed?.time))) }
                            catch (error: CancellationException) { throw error }
                            catch (error: Exception) { dispatch(Message.DeadlineFinished(intent.cardId, false)) }
                        }
                    }
                }
                is Intent.DeleteCard -> if (intent.cardId !in state().deletingCards) {
                    dispatch(Message.CardDeleteStarted(intent.cardId))
                    scope.launch {
                        try { dispatch(Message.CardDeleteFinished(intent.cardId, deleteCard(intent.cardId))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.CardDeleteFinished(intent.cardId, false)) }
                    }
                }
                is Intent.SetCardDone -> if (intent.cardId !in state().savingStatuses) {
                    dispatch(Message.StatusStarted(intent.cardId))
                    scope.launch {
                        try { dispatch(Message.StatusFinished(intent.cardId, setCardDone(intent.cardId, intent.isDone))) }
                        catch (error: CancellationException) { throw error }
                        catch (error: Exception) { dispatch(Message.StatusFinished(intent.cardId, false)) }
                    }
                }
            }
        }

        private fun updateLink(id: CardLinkId, action: suspend () -> Boolean) {
            if (id in state().updatingLinks) return
            dispatch(Message.LinkStarted(id))
            scope.launch {
                try { dispatch(Message.LinkFinished(id, action())) }
                catch (error: CancellationException) { throw error }
                catch (error: Exception) { dispatch(Message.LinkFinished(id, false)) }
            }
        }

        private fun updateLabel(id: CardId, action: suspend () -> Boolean) {
            if (id in state().savingLabels) return
            dispatch(Message.LabelStarted(id))
            scope.launch {
                try { dispatch(Message.LabelFinished(id, action())) }
                catch (error: CancellationException) { throw error }
                catch (error: Exception) { dispatch(Message.LabelFinished(id, false)) }
            }
        }

        private fun updateChecklist(id: ChecklistItemId, action: suspend () -> Boolean) {
            if (id in state().updatingChecklist) return
            dispatch(Message.ChecklistStarted(id))
            scope.launch {
                try { dispatch(Message.ChecklistFinished(id, action())) }
                catch (error: CancellationException) { throw error }
                catch (error: Exception) { dispatch(Message.ChecklistFinished(id, false)) }
            }
        }

        private fun dismissSummary(weekStart: LocalDate) {
            if (state().weekSummary?.weekStart != weekStart || state().dismissingWeekSummary) return
            dispatch(Message.WeekSummaryDismissStarted)
            scope.launch {
                try {
                    dismissWeekSummary(weekStart)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    dispatch(Message.WeekSummaryDismissFailed(weekStart))
                }
            }
        }

        private fun start() {
            scope.launch {
                observeCurrentWeek().retryWhen { _, _ ->
                    delay(30_000)
                    true
                }.collect { dispatch(Message.WeekLoaded(it)) }
            }
            scope.launch {
                observePendingWeekSummary().retryWhen { _, _ ->
                    delay(30_000)
                    true
                }.collect { dispatch(Message.WeekSummaryLoaded(it)) }
            }
            scope.launch {
                while (isActive) {
                    val now = clock.now()
                    dispatch(Message.TodayChanged(now.toLocalDateTime(timeZoneProvider.current()), now))
                    delay(30_000)
                }
            }
            subscribeProjects()
            subscribeFilter()
            scope.launch {
                var initialized = false
                var latestSeen = 0L
                try {
                    observeLatestUndo().collect { action ->
                        if (!initialized) { latestSeen = action?.id ?: 0L; initialized = true }
                        else if (action != null && action.id > latestSeen) { latestSeen = action.id; dispatch(Message.UndoAvailable(action)) }
                    }
                } catch (error: CancellationException) { throw error }
            }
        }

        private fun subscribeFilter() {
            filterSubscription?.cancel()
            dispatch(Message.FilterReading)
            filterSubscription = scope.launch {
                try { observeHideCompleted().collect { dispatch(Message.FilterLoaded(it)) } }
                catch (error: CancellationException) { throw error }
                catch (error: Exception) { dispatch(Message.FilterReadFailed) }
            }
        }

        private fun subscribeProjects() {
            projectsSubscription?.cancel()
            dispatch(Message.ProjectsReading)
            projectsSubscription = scope.launch {
                try {
                    observeProjects().collect { projects ->
                        dispatch(Message.ProjectsLoaded(projects))
                        if (state().observingProjectProgress) subscribeProjectBoards(projects)
                        val selected = state().selectedProjectId
                        if (selected == null || projects.none { it.id == selected }) select(projects.firstOrNull()?.id)
                    }
                } catch (error: CancellationException) { throw error }
                catch (error: Exception) { dispatch(Message.ProjectsFailed) }
            }
        }

        private fun subscribeProjectBoards(projects: List<Project>) {
            val ids = projects.map { it.id }.toSet()
            (projectBoardSubscriptions.keys - ids).forEach { id -> projectBoardSubscriptions.remove(id)?.cancel() }
            projects.forEach { project ->
                if (project.id !in projectBoardSubscriptions) {
                    projectBoardSubscriptions[project.id] = scope.launch {
                        try { observeBoard(project.id).collect { dispatch(Message.ProjectBoardLoaded(project.id, it)) } }
                        catch (error: CancellationException) { throw error }
                        catch (_: Exception) { dispatch(Message.ProjectBoardLoaded(project.id, null)) }
                    }
                }
            }
        }

        /** Карточка, которую нужно открыть после загрузки доски; сбрасывается после первой загрузки. */
        private var pendingCard: CardId? = null

        private fun openPendingCard() {
            val board = state().board ?: return
            val card = pendingCard ?: return
            pendingCard = null
            if (board.columns.any { column -> column.cards.any { it.id == card } }) dispatch(Message.CardSelected(card))
        }

        private fun select(projectId: ProjectId?) {
            boardSubscription?.cancel()
            dispatch(Message.ProjectSelected(projectId))
            if (projectId != null) subscribeBoard(projectId)
        }

        private fun subscribeBoard(projectId: ProjectId) {
            boardSubscription?.cancel()
            dispatch(Message.BoardReading)
            boardSubscription = scope.launch {
                try { observeBoard(projectId).collect { dispatch(Message.BoardLoaded(it)); openPendingCard() } }
                catch (error: CancellationException) { throw error }
                catch (error: Exception) { dispatch(Message.BoardFailed) }
            }
        }
    }

    private object ReducerImpl : Reducer<State, Message> {
        override fun State.reduce(msg: Message): State =
            when (msg) {
                is Message.UndoAvailable -> copy(undoNotice = msg.action, undoBusy = false, undoError = null)
                is Message.UndoDismissed -> if (undoNotice?.id == msg.id) copy(undoNotice = null, undoError = null) else this
                is Message.UndoStarted -> if (undoNotice?.id == msg.id) copy(undoBusy = true, undoError = null) else this
                is Message.UndoFinished -> if (undoNotice?.id != msg.id) this else if (msg.error == null) copy(undoNotice = null, undoBusy = false, undoError = null) else copy(undoBusy = false, undoError = msg.error)
                is Message.CardSelected -> copy(selectedCardId = msg.id)
                is Message.TodayChanged -> copy(today = msg.date.date, nowLocal = msg.date, nowInstant = msg.now)
                is Message.CardDeleteStarted -> copy(deletingCards = deletingCards + msg.id, cardDeleteFailures = cardDeleteFailures - msg.id)
                is Message.CardDeleteFinished -> copy(deletingCards = deletingCards - msg.id, cardDeleteFailures = if (msg.success) cardDeleteFailures - msg.id else cardDeleteFailures + msg.id)
                is Message.StatusStarted -> copy(savingStatuses = savingStatuses + msg.id, statusFailures = statusFailures - msg.id)
                is Message.StatusFinished -> copy(savingStatuses = savingStatuses - msg.id, statusFailures = if (msg.success) statusFailures - msg.id else statusFailures + msg.id)
                is Message.CommentStarted -> copy(addingComments = addingComments + msg.id, commentFailures = commentFailures - msg.id)
                is Message.CommentFinished -> copy(
                    addingComments = addingComments - msg.id,
                    commentFailures = if (msg.success) commentFailures - msg.id else commentFailures + msg.id,
                    commentVersions = if (msg.success) commentVersions + (msg.id to ((commentVersions[msg.id] ?: 0) + 1)) else commentVersions,
                )
                is Message.LinkAddStarted -> copy(addingLinks = addingLinks + msg.id, linkAddFailures = linkAddFailures - msg.id)
                is Message.LinkAddFinished -> copy(
                    addingLinks = addingLinks - msg.id,
                    linkAddFailures = if (msg.success) linkAddFailures - msg.id else linkAddFailures + msg.id,
                    linkAddVersions = if (msg.success) linkAddVersions + (msg.id to ((linkAddVersions[msg.id] ?: 0) + 1)) else linkAddVersions,
                )
                is Message.LinkStarted -> copy(updatingLinks = updatingLinks + msg.id, linkFailures = linkFailures - msg.id)
                is Message.LinkFinished -> copy(updatingLinks = updatingLinks - msg.id, linkFailures = if (msg.success) linkFailures - msg.id else linkFailures + msg.id)
                is Message.LabelStarted -> copy(savingLabels = savingLabels + msg.id, labelFailures = labelFailures - msg.id)
                is Message.LabelFinished -> copy(
                    savingLabels = savingLabels - msg.id,
                    labelFailures = if (msg.success) labelFailures - msg.id else labelFailures + msg.id,
                    labelVersions = if (msg.success) labelVersions + (msg.id to ((labelVersions[msg.id] ?: 0) + 1)) else labelVersions,
                )
                is Message.ChecklistAddStarted -> copy(addingChecklist = addingChecklist + msg.id, checklistAddFailures = checklistAddFailures - msg.id)
                is Message.ChecklistAddFinished -> copy(
                    addingChecklist = addingChecklist - msg.id,
                    checklistAddFailures = if (msg.success) checklistAddFailures - msg.id else checklistAddFailures + msg.id,
                    checklistAddVersions = if (msg.success) checklistAddVersions + (msg.id to ((checklistAddVersions[msg.id] ?: 0) + 1)) else checklistAddVersions,
                )
                is Message.ChecklistStarted -> copy(updatingChecklist = updatingChecklist + msg.id, checklistFailures = checklistFailures - msg.id)
                is Message.ChecklistFinished -> copy(updatingChecklist = updatingChecklist - msg.id, checklistFailures = if (msg.success) checklistFailures - msg.id else checklistFailures + msg.id)
                is Message.TitleStarted -> copy(savingTitles = savingTitles + msg.id, titleFailures = titleFailures - msg.id)
                is Message.TitleFinished -> copy(savingTitles = savingTitles - msg.id, titleFailures = if (msg.success) titleFailures - msg.id else titleFailures + msg.id)
                is Message.DescriptionStarted -> copy(savingDescriptions = savingDescriptions + msg.id, descriptionFailures = descriptionFailures - msg.id)
                is Message.DescriptionFinished -> copy(savingDescriptions = savingDescriptions - msg.id, descriptionFailures = if (msg.success) descriptionFailures - msg.id else descriptionFailures + msg.id)
                is Message.DeadlineStarted -> copy(savingDeadlines = savingDeadlines + msg.id, deadlineFailures = deadlineFailures - msg.id)
                is Message.DeadlineFinished -> copy(savingDeadlines = savingDeadlines - msg.id,
                    deadlineFailures = if (msg.success) deadlineFailures - msg.id else deadlineFailures + msg.id)
                is Message.WeekLoaded -> copy(week = msg.week.period, timeUntilClose = msg.week.timeUntilClose)
                is Message.WeekSummaryLoaded -> if (weekSummary?.weekStart == msg.summary?.weekStart) {
                    copy(weekSummary = msg.summary)
                } else {
                    copy(weekSummary = msg.summary, dismissingWeekSummary = false, weekSummaryDismissFailed = false)
                }
                Message.WeekSummaryDismissStarted -> copy(dismissingWeekSummary = true, weekSummaryDismissFailed = false)
                is Message.WeekSummaryDismissFailed -> if (weekSummary?.weekStart == msg.weekStart) {
                    copy(dismissingWeekSummary = false, weekSummaryDismissFailed = true)
                } else this
                Message.FilterReading -> copy(filterLoading = true, filterError = false, filterReadError = false)
                is Message.FilterLoaded -> copy(hideCompleted = msg.value, filterLoading = false, filterError = false, filterReadError = false)
                Message.FilterSaving -> copy(filterSaving = true, filterError = false)
                is Message.FilterSaved -> copy(filterSaving = false, hideCompleted = msg.value)
                Message.FilterReadFailed -> copy(filterLoading = false, filterError = true, filterReadError = true)
                Message.FilterWriteFailed -> copy(filterSaving = false, filterError = true)
                Message.ProjectsReading -> copy(projectsLoading = true, projectsError = false)
                Message.ProjectsFailed -> copy(projectsLoading = false, projectsError = true)
                Message.BoardReading -> copy(boardLoading = true, boardError = false)
                Message.BoardFailed -> copy(boardLoading = false, boardError = true)
                is Message.CardMoveStarted -> copy(movingCards = movingCards + msg.id, cardMoveFailures = cardMoveFailures - msg.id)
                is Message.CardMoveFinished -> copy(movingCards = movingCards - msg.id,
                    cardMoveFailures = if (msg.success) cardMoveFailures - msg.id else cardMoveFailures + msg.id)
                is Message.MoveStarted -> copy(movingColumns = movingColumns + msg.id, moveFailures = moveFailures - msg.id)
                is Message.MoveFinished -> copy(movingColumns = movingColumns - msg.id,
                    moveFailures = if (msg.success) moveFailures - msg.id else moveFailures + msg.id)
                is Message.DeleteStarted -> copy(deletingColumns = deletingColumns + msg.id, deleteFailures = deleteFailures - msg.id)
                is Message.DeleteFinished -> copy(deletingColumns = deletingColumns - msg.id,
                    deleteFailures = if (msg.success) deleteFailures - msg.id else deleteFailures + msg.id)
                is Message.RenameStarted -> copy(renamingColumns = renamingColumns + msg.id, renameFailures = renameFailures - msg.id)
                is Message.RenameFinished -> copy(renamingColumns = renamingColumns - msg.id,
                    renameFailures = if (msg.success) renameFailures - msg.id else renameFailures + msg.id)
                is Message.ProjectsLoaded -> copy(projects = msg.projects, projectBoards = projectBoards.filterKeys { id -> msg.projects.any { it.id == id } }, projectsLoading = false, projectsError = false)
                Message.ProjectProgressStarted -> copy(observingProjectProgress = true)
                is Message.ProjectBoardLoaded -> copy(projectBoards = if (msg.board == null) projectBoards - msg.id else projectBoards + (msg.id to msg.board))
                is Message.ProjectSelected -> copy(selectedProjectId = msg.projectId, selectedCardId = null, board = null, boardLoading = msg.projectId != null, boardError = false)
                is Message.BoardLoaded -> copy(
                    board = msg.board,
                    boardLoading = false,
                    boardError = false,
                    selectedCardId = selectedCardId?.takeIf { id -> msg.board?.columns?.any { column -> column.cards.any { it.id == id } } == true },
                )
                is Message.ProjectDialogChanged -> copy(projectDialogOpen = msg.open, projectCreationError = false)
                Message.ProjectCreationStarted -> copy(isCreatingProject = true, projectCreationError = false)
                Message.ProjectCreationSucceeded -> copy(projectDialogOpen = false, isCreatingProject = false)
                Message.ProjectCreationFailed -> copy(isCreatingProject = false, projectCreationError = true)
            }
    }
}
