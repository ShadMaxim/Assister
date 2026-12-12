package app.assister.inbox.impl.store

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.time.parseCardDeadlineInput
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.InboxCard
import app.assister.domain.api.model.InboxColumn
import app.assister.domain.api.model.InboxDeadlineChange
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.UndoAction
import app.assister.domain.api.model.UndoKind
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.usecase.AddInboxCardUseCase
import app.assister.domain.api.usecase.MoveInboxCardUseCase
import app.assister.domain.api.usecase.ObserveBoardWeekUseCase
import app.assister.domain.api.usecase.ObserveInboxColumnsUseCase
import app.assister.domain.api.usecase.ObserveInboxUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.api.usecase.SetInboxCardDeadlineUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.inbox.impl.store.InboxStore.Intent
import app.assister.inbox.impl.store.InboxStore.State
import app.assister.inbox.impl.store.InboxStore.Triage
import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Inject
class InboxStoreFactory(
    private val storeFactory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val observeInbox: ObserveInboxUseCase,
    private val observeWeek: ObserveBoardWeekUseCase,
    private val addInboxCard: AddInboxCardUseCase,
    private val setCardDone: SetCardDoneUseCase,
    private val observeProjects: ObserveProjectsUseCase,
    private val observeColumns: ObserveInboxColumnsUseCase,
    private val setInboxDeadline: SetInboxCardDeadlineUseCase,
    private val moveInboxCard: MoveInboxCardUseCase,
    private val undoAction: UndoActionUseCase,
) {
    fun create(): InboxStore = object : InboxStore, Store<Intent, State, Nothing> by storeFactory.create(
        name = "InboxStore",
        initialState = State.Initial,
        bootstrapper = SimpleBootstrapper(Unit),
        executorFactory = ::Executor,
        reducer = ReducerImpl,
    ) {}

    private sealed interface Message {
        data class DraftEdited(val text: String) : Message
        data object AddStarted : Message
        data class AddFinished(val success: Boolean) : Message
        data object Loading : Message
        data object LoadFailed : Message
        data class CardsLoaded(val cards: List<InboxCard>) : Message
        data class WeekChanged(val number: Int) : Message
        data class StatusSaving(val cardId: CardId) : Message
        data class StatusSaved(val cardId: CardId, val success: Boolean) : Message
        data class CardSelected(val id: CardId) : Message
        data class CardSelectionRequested(val id: CardId) : Message
        data class TriageOpened(val id: CardId) : Message
        data class TriageClosed(val id: CardId) : Message
        data class ProjectsLoaded(val projects: List<Project>) : Message
        data object ProjectsLoading : Message
        data object ProjectsFailed : Message
        data class ProjectChosen(val id: ProjectId) : Message
        data class ColumnsLoaded(val projectId: ProjectId, val columns: List<InboxColumn>) : Message
        data class ColumnsFailed(val projectId: ProjectId) : Message
        data class ColumnChosen(val id: ColumnId) : Message
        data class DeadlineEdited(val text: String) : Message
        data object DeadlineInvalid : Message
        data object TriageSaving : Message
        data class TriageFailed(val id: CardId, val error: String) : Message
        data class UndoAvailable(val action: UndoAction) : Message
        data class UndoStarted(val id: Long) : Message
        data class UndoFailed(val id: Long, val error: String) : Message
        data class UndoDismissed(val id: Long) : Message
    }

    private inner class Executor : CoroutineExecutor<Intent, Unit, State, Message, Nothing>(dispatchers.main + kotlinx.coroutines.SupervisorJob(dispatchers.profileJob)) {
        private var cardsJob: Job? = null
        private var projectsJob: Job? = null
        private var columnsJob: Job? = null
        private var undoTimer: Job? = null

        override fun executeAction(action: Unit) {
            subscribeCards()
            scope.launch {
                recovering(onFailure = {}) {
                    observeWeek().collect { dispatch(Message.WeekChanged(it.number)) }
                }
            }
        }

        override fun executeIntent(intent: Intent) {
            when (intent) {
                is Intent.EditDraft -> if (!state().adding) dispatch(Message.DraftEdited(intent.text))
                Intent.Submit -> addCard()
                is Intent.SetDone -> setDone(intent.cardId, intent.isDone)
                Intent.Retry -> subscribeCards()
                is Intent.MoveSelection -> moveSelection(intent.offset)
                is Intent.SelectCard -> dispatch(Message.CardSelectionRequested(intent.cardId))
                is Intent.OpenTriage -> openTriage(intent.cardId)
                Intent.CancelTriage -> state().triage?.takeUnless { it.saving }?.let { closeTriage(it.cardId) }
                is Intent.ChooseProject -> chooseProject(intent.id)
                is Intent.ChooseProjectByNumber -> {
                    state().triage?.projects?.take(5)?.getOrNull(intent.number - 1)?.let { chooseProject(it.id) }
                }
                is Intent.ChooseColumn -> {
                    val triage = state().triage
                    if (triage != null && !triage.saving && triage.columns.orEmpty().any { it.id == intent.id }) {
                        dispatch(Message.ColumnChosen(intent.id))
                    }
                }
                is Intent.EditDeadline -> {
                    if (state().triage?.saving == false) dispatch(Message.DeadlineEdited(intent.text))
                }
                Intent.KeepInInbox -> keepInInbox()
                Intent.MoveToProject -> moveToProject()
                Intent.RetryDestinations -> retryDestinations()
                is Intent.UndoMove -> undoMove(intent.id)
            }
        }

        private fun subscribeCards() {
            cardsJob?.cancel()
            dispatch(Message.Loading)
            cardsJob = scope.launch {
                recovering(onFailure = { dispatch(Message.LoadFailed) }) {
                    observeInbox().collect { cards ->
                        val wasOpen = state().triage != null
                        dispatch(Message.CardsLoaded(cards))
                        if (wasOpen && state().triage == null) stopDestinations()
                    }
                }
            }
        }

        private fun addCard() {
            val state = state()
            val title = state.draft.trim()
            if (state.adding || title.isEmpty()) return
            dispatch(Message.AddStarted)
            scope.launch {
                val success = recovering(onFailure = { false }) { addInboxCard(title, CardSource.Manual) != null }
                dispatch(Message.AddFinished(success))
            }
        }

        private fun setDone(cardId: CardId, isDone: Boolean) {
            val state = state()
            val card = state.cards?.firstOrNull { it.id == cardId } ?: return
            if (card.isDone == isDone || cardId in state.savingStatuses) return
            dispatch(Message.StatusSaving(cardId))
            scope.launch {
                val success = recovering(onFailure = { false }) { setCardDone(cardId, isDone) }
                dispatch(Message.StatusSaved(cardId, success))
            }
        }

        private fun moveSelection(offset: Int) {
            val state = state()
            if (state.triage != null) return
            val cards = state.orderedCards
            if (cards.isEmpty()) return
            val index = cards.indexOfFirst { it.id == state.selectedCardId }
            val next = if (index == -1) {
                if (offset > 0) 0 else cards.lastIndex
            } else {
                (index + offset).coerceIn(0, cards.lastIndex)
            }
            dispatch(Message.CardSelected(cards[next].id))
        }

        private fun openTriage(requestedId: CardId?) {
            val state = state()
            val id = requestedId ?: state.selectedCardId ?: return
            if (state.triage?.saving == true || state.triage?.cardId == id) return
            if (state.cards.orEmpty().none { it.id == id }) return
            stopDestinations()
            dispatch(Message.TriageOpened(id))
            subscribeProjects()
        }

        private fun closeTriage(id: CardId) {
            if (state().triage?.cardId != id) return
            stopDestinations()
            dispatch(Message.TriageClosed(id))
        }

        private fun stopDestinations() {
            projectsJob?.cancel()
            columnsJob?.cancel()
        }

        private fun subscribeProjects() {
            projectsJob?.cancel()
            dispatch(Message.ProjectsLoading)
            projectsJob = scope.launch {
                recovering(onFailure = { dispatch(Message.ProjectsFailed) }) {
                    observeProjects().collect { projects ->
                        dispatch(Message.ProjectsLoaded(projects))
                        if (state().triage?.projectId == null) columnsJob?.cancel()
                    }
                }
            }
        }

        private fun chooseProject(id: ProjectId) {
            val triage = state().triage ?: return
            if (triage.saving || triage.projectId == id || triage.projects.orEmpty().none { it.id == id }) return
            dispatch(Message.ProjectChosen(id))
            subscribeColumns(id)
        }

        private fun subscribeColumns(projectId: ProjectId) {
            columnsJob?.cancel()
            columnsJob = scope.launch {
                recovering(onFailure = { dispatch(Message.ColumnsFailed(projectId)) }) {
                    observeColumns(projectId).collect { dispatch(Message.ColumnsLoaded(projectId, it)) }
                }
            }
        }

        private fun retryDestinations() {
            val triage = state().triage ?: return
            if (triage.projectsFailed) subscribeProjects()
            if (triage.columnsFailed) triage.projectId?.let(::subscribeColumns)
        }

        private fun deadlineChange(triage: Triage): InboxDeadlineChange? {
            val text = triage.deadlineDraft ?: return InboxDeadlineChange.Keep
            if (text.isBlank()) return InboxDeadlineChange.Set(null)
            val deadline = parseCardDeadlineInput(text)
            if (deadline == null) {
                dispatch(Message.DeadlineInvalid)
                return null
            }
            return InboxDeadlineChange.Set(deadline.date, deadline.time)
        }

        private fun keepInInbox() {
            val triage = state().triage ?: return
            if (triage.saving) return
            when (val change = deadlineChange(triage)) {
                InboxDeadlineChange.Keep -> closeTriage(triage.cardId)
                is InboxDeadlineChange.Set -> {
                    dispatch(Message.TriageSaving)
                    scope.launch {
                        recovering(
                            onFailure = {
                                dispatch(Message.TriageFailed(triage.cardId, "Не удалось сохранить дедлайн"))
                            },
                            block = {
                                if (setInboxDeadline.withTime(triage.cardId, change.date, change.time)) closeTriage(triage.cardId)
                                else dispatch(Message.TriageFailed(triage.cardId, "Карточка больше недоступна"))
                            },
                        )
                    }
                }
                null -> Unit
            }
        }

        private fun moveToProject() {
            val state = state()
            val triage = state.triage?.takeIf { it.canMove } ?: return
            val card = state.cards?.firstOrNull { it.id == triage.cardId } ?: return
            val project = triage.project ?: return
            val column = triage.column ?: return
            val deadline = deadlineChange(triage) ?: return
            dispatch(Message.TriageSaving)
            scope.launch {
                recovering(
                    onFailure = {
                        dispatch(Message.TriageFailed(card.id, "Не удалось переместить карточку"))
                    },
                    block = {
                        val undoId = moveInboxCard(card.id, project.id, column.id, deadline)
                        if (undoId == null) {
                            dispatch(Message.TriageFailed(card.id, "Карточка или выбранная колонка больше недоступна"))
                        } else {
                            closeTriage(card.id)
                            dispatch(Message.UndoAvailable(UndoAction(undoId, card.id, UndoKind.Move, card.title, project.name, column.title)))
                            startUndoTimer(undoId)
                        }
                    },
                )
            }
        }

        private fun undoMove(id: Long) {
            val state = state()
            if (state.undoNotice?.id != id || state.undoBusy) return
            undoTimer?.cancel()
            dispatch(Message.UndoStarted(id))
            scope.launch {
                val result = recovering(onFailure = { UndoResult.Unavailable("Не удалось отменить перенос") }) { undoAction(id) }
                when (result) {
                    UndoResult.Applied, UndoResult.AlreadyUndone -> dispatch(Message.UndoDismissed(id))
                    is UndoResult.Conflict -> showUndoError(id, result.reason)
                    is UndoResult.Unavailable -> showUndoError(id, result.reason)
                }
            }
        }

        private fun showUndoError(id: Long, reason: String) {
            if (state().undoNotice?.id != id) return
            dispatch(Message.UndoFailed(id, reason))
            startUndoTimer(id)
        }

        private fun startUndoTimer(id: Long) {
            undoTimer?.cancel()
            undoTimer = scope.launch {
                delay(8_000)
                dispatch(Message.UndoDismissed(id))
            }
        }

        private inline fun <T> recovering(onFailure: () -> T, block: () -> T): T = try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            onFailure()
        }
    }

    private object ReducerImpl : Reducer<State, Message> {
        override fun State.reduce(msg: Message): State = when (msg) {
            is Message.DraftEdited -> copy(draft = msg.text, addFailed = false)
            Message.AddStarted -> copy(adding = true, addFailed = false)
            is Message.AddFinished -> copy(draft = if (msg.success) "" else draft, adding = false, addFailed = !msg.success)
            Message.Loading -> copy(loading = cards == null, loadFailed = false)
            Message.LoadFailed -> copy(loading = false, loadFailed = true)
            is Message.CardsLoaded -> withCards(msg.cards)
            is Message.WeekChanged -> copy(weekNumber = msg.number)
            is Message.StatusSaving -> copy(
                savingStatuses = savingStatuses + msg.cardId,
                failedStatuses = failedStatuses - msg.cardId,
            )
            is Message.StatusSaved -> copy(
                savingStatuses = savingStatuses - msg.cardId,
                failedStatuses = if (!msg.success && cards.orEmpty().any { it.id == msg.cardId }) {
                    failedStatuses + msg.cardId
                } else {
                    failedStatuses
                },
            )
            is Message.CardSelected -> copy(selectedCardId = msg.id, pendingSelectedCardId = null)
            is Message.CardSelectionRequested -> if (cards.orEmpty().any { it.id == msg.id }) {
                copy(selectedCardId = msg.id, pendingSelectedCardId = null)
            } else {
                copy(selectedCardId = null, pendingSelectedCardId = msg.id)
            }
            is Message.TriageOpened -> copy(selectedCardId = msg.id, triage = Triage(msg.id))
            is Message.TriageClosed -> if (triage?.cardId == msg.id) copy(triage = null) else this
            Message.ProjectsLoading -> editTriage { copy(projectsFailed = false) }
            Message.ProjectsFailed -> editTriage { copy(projectsFailed = true) }
            is Message.ProjectsLoaded -> editTriage {
                if (projectId != null && msg.projects.none { it.id == projectId }) {
                    copy(projects = msg.projects, projectId = null, columnId = null, columns = null, projectsFailed = false, columnsFailed = false)
                } else {
                    copy(projects = msg.projects, projectsFailed = false)
                }
            }
            is Message.ProjectChosen -> editTriage {
                copy(projectId = msg.id, columnId = null, columns = null, columnsFailed = false, error = null)
            }
            is Message.ColumnsLoaded -> editTriage {
                if (projectId != msg.projectId) this else {
                    val selected = if (columns == null) msg.columns.firstOrNull { it.kind == ColumnKind.CurrentWeek }?.id
                    else columnId?.takeIf { id -> msg.columns.any { it.id == id } }
                    copy(columns = msg.columns, columnId = selected, columnsFailed = false)
                }
            }
            is Message.ColumnsFailed -> editTriage {
                if (projectId == msg.projectId) copy(columnsFailed = true) else this
            }
            is Message.ColumnChosen -> editTriage { copy(columnId = msg.id, error = null) }
            is Message.DeadlineEdited -> editTriage { copy(deadlineDraft = msg.text, deadlineInvalid = false, error = null) }
            Message.DeadlineInvalid -> editTriage { copy(deadlineInvalid = true) }
            Message.TriageSaving -> editTriage { copy(saving = true, error = null) }
            is Message.TriageFailed -> editTriage {
                if (cardId == msg.id) copy(saving = false, error = msg.error) else this
            }
            is Message.UndoAvailable -> copy(undoNotice = msg.action, undoBusy = false, undoError = null)
            is Message.UndoStarted -> if (undoNotice?.id == msg.id) copy(undoBusy = true, undoError = null) else this
            is Message.UndoFailed -> if (undoNotice?.id == msg.id) copy(undoBusy = false, undoError = msg.error) else this
            is Message.UndoDismissed -> if (undoNotice?.id == msg.id) copy(undoNotice = null, undoBusy = false, undoError = null) else this
        }

        private fun State.withCards(cards: List<InboxCard>): State {
            val ids = cards.mapTo(mutableSetOf(), InboxCard::id)
            return copy(
                cards = cards,
                loading = false,
                loadFailed = false,
                selectedCardId = pendingSelectedCardId?.takeIf { it in ids } ?: selectedCardId?.takeIf { it in ids },
                pendingSelectedCardId = null,
                triage = triage?.takeIf { it.cardId in ids },
                failedStatuses = failedStatuses.intersect(ids),
            )
        }

        private inline fun State.editTriage(transform: Triage.() -> Triage): State =
            triage?.let { copy(triage = it.transform()) } ?: this
    }
}
