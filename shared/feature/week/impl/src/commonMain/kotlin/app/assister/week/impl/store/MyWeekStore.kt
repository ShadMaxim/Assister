package app.assister.week.impl.store

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.CurrentWeekState
import app.assister.domain.api.model.MyWeekCard
import app.assister.domain.api.model.MyWeekGroup
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.usecase.AddCardUseCase
import app.assister.domain.api.usecase.MoveCardUseCase
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveCurrentWeekUseCase
import app.assister.domain.api.usecase.ObserveHideCompletedUseCase
import app.assister.domain.api.usecase.ObserveMyWeekUseCase
import app.assister.domain.api.usecase.ObserveWeeklyTargetUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.api.usecase.SetHideCompletedUseCase
import app.assister.week.impl.store.MyWeekStore.Intent
import app.assister.week.impl.store.MyWeekStore.Label
import app.assister.week.impl.store.MyWeekStore.State
import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

interface MyWeekStore : Store<Intent, State, Label> {
    sealed interface Intent {
        data class SetCardDone(val cardId: CardId, val isDone: Boolean) : Intent
        data class SelectCard(val cardId: CardId) : Intent
        data class MoveSelection(val offset: Int) : Intent
        data class OpenCard(val cardId: CardId?) : Intent
        data class ToggleDone(val projectId: ProjectId) : Intent
        data class ToggleProject(val projectId: ProjectId) : Intent
        data class SetHideCompleted(val value: Boolean) : Intent
        data class SplitReviewCard(val cardId: CardId, val title: String) : Intent
        data class DeferReviewCard(val cardId: CardId) : Intent
        data class KeepReviewCard(val cardId: CardId) : Intent
        data object Retry : Intent
    }

    data class State(
        val groups: List<MyWeekGroup> = emptyList(),
        val week: CurrentWeekState? = null,
        val forecast: app.assister.domain.api.model.week.WeekForecast? = null,
        val loading: Boolean = true,
        val error: Boolean = false,
        val hideCompleted: Boolean = false,
        val filterBusy: Boolean = false,
        /** Группы, где скрытые выполненные раскрыты строкой «+ N выполнено». */
        val expanded: Set<ProjectId> = emptySet(),
        val collapsedProjects: Set<ProjectId> = emptySet(),
        val selectedCardId: CardId? = null,
        val savingStatuses: Set<CardId> = emptySet(),
        val statusFailures: Set<CardId> = emptySet(),
        val reviewBusyCardIds: Set<CardId> = emptySet(),
        val reviewKeptCardIds: Set<CardId> = emptySet(),
        val reviewFailureCardIds: Set<CardId> = emptySet(),
        val clockTick: Long = 0,
        val weeklyTarget: Int? = null,
    ) {
        /** Видимые строки по порядку: выбор ↑/↓ идёт по ним через границы групп. */
        val visibleCards: List<MyWeekCard>
            get() = groups.filterNot { it.projectId in collapsedProjects }.flatMap { group -> group.cards.filter { !hideCompleted || !it.isDone || group.projectId in expanded } }

        companion object { val Initial = State() }
    }

    sealed interface Label {
        data class OpenCard(val projectId: ProjectId, val cardId: CardId) : Label
    }
}

private fun MyWeekStore.State.reviewableCard(cardId: CardId): MyWeekCard? = groups.asSequence()
    .flatMap { it.cards.asSequence() }
    .firstOrNull { it.id == cardId && !it.isDone && it.carryCount >= 2 }

@Inject
class MyWeekStoreFactory(
    private val storeFactory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val observeMyWeek: ObserveMyWeekUseCase,
    private val observeCurrentWeek: ObserveCurrentWeekUseCase,
    private val observeForecast: app.assister.domain.api.usecase.ObserveWeekForecastUseCase,
    private val observeHideCompleted: ObserveHideCompletedUseCase,
    private val observeWeeklyTarget: ObserveWeeklyTargetUseCase,
    private val setHideCompleted: SetHideCompletedUseCase,
    private val setCardDone: SetCardDoneUseCase,
    private val observeBoard: ObserveBoardUseCase,
    private val addCard: AddCardUseCase,
    private val moveCard: MoveCardUseCase,
) {
    fun create(): MyWeekStore = object : MyWeekStore, Store<Intent, State, Label> by storeFactory.create(
        name = "MyWeekStore",
        initialState = State.Initial,
        bootstrapper = SimpleBootstrapper(Unit),
        executorFactory = ::Executor,
        reducer = ReducerImpl,
    ) {}

    private sealed interface Message {
        data class Loaded(val groups: List<MyWeekGroup>) : Message
        data object Failed : Message
        data object Loading : Message
        data class Week(val week: CurrentWeekState) : Message
        data class Forecast(val forecast: app.assister.domain.api.model.week.WeekForecast) : Message
        data class WeeklyTarget(val value: Int?) : Message
        data class Filter(val value: Boolean) : Message
        data class FilterBusy(val busy: Boolean) : Message
        data class Selected(val cardId: CardId?) : Message
        data class Toggled(val projectId: ProjectId) : Message
        data class ProjectToggled(val projectId: ProjectId) : Message
        data class StatusSaving(val cardId: CardId) : Message
        data class StatusDone(val cardId: CardId, val failed: Boolean) : Message
        data class ReviewStarted(val cardId: CardId) : Message
        data class ReviewFinished(val cardId: CardId, val failed: Boolean) : Message
        data class ReviewKept(val cardId: CardId) : Message
        data object ClockTick : Message
    }

    private inner class Executor : CoroutineExecutor<Intent, Unit, State, Message, Label>(dispatchers.main + kotlinx.coroutines.SupervisorJob(dispatchers.profileJob)) {
        private var groupsJob: Job? = null

        override fun executeAction(action: Unit) {
            subscribeGroups()
            scope.launch {
                while (true) {
                    delay(60_000L)
                    dispatch(Message.ClockTick)
                }
            }
            scope.launch {
                try { observeCurrentWeek().collect { dispatch(Message.Week(it)) } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { }
            }
            scope.launch {
                try { observeForecast().collect { dispatch(Message.Forecast(it)) } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { }
            }
            scope.launch {
                try { observeHideCompleted().collect { dispatch(Message.Filter(it)) } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { }
            }
            scope.launch {
                try { observeWeeklyTarget().collect { dispatch(Message.WeeklyTarget(it)) } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { }
            }
        }

        override fun executeIntent(intent: Intent) {
            when (intent) {
                is Intent.SetCardDone -> setDone(intent.cardId, intent.isDone)
                is Intent.SelectCard -> if (state().visibleCards.any { it.id == intent.cardId }) dispatch(Message.Selected(intent.cardId))
                is Intent.MoveSelection -> {
                    val cards = state().visibleCards
                    val index = cards.indexOfFirst { it.id == state().selectedCardId }
                    val next = if (index < 0) (if (intent.offset > 0) 0 else cards.lastIndex) else (index + intent.offset).coerceIn(0, cards.lastIndex)
                    cards.getOrNull(next)?.let { dispatch(Message.Selected(it.id)) }
                }
                is Intent.OpenCard -> {
                    val id = intent.cardId ?: state().selectedCardId ?: return
                    val card = state().groups.firstNotNullOfOrNull { group -> group.cards.firstOrNull { it.id == id } } ?: return
                    dispatch(Message.Selected(id))
                    publish(Label.OpenCard(card.projectId, card.id))
                }
                is Intent.ToggleDone -> dispatch(Message.Toggled(intent.projectId))
                is Intent.ToggleProject -> dispatch(Message.ProjectToggled(intent.projectId))
                is Intent.SetHideCompleted -> if (!state().filterBusy) {
                    dispatch(Message.FilterBusy(true))
                    scope.launch {
                        try { setHideCompleted(intent.value); dispatch(Message.Filter(intent.value)) }
                        catch (error: CancellationException) { throw error }
                        catch (_: Exception) { }
                        dispatch(Message.FilterBusy(false))
                    }
                }
                is Intent.SplitReviewCard -> reviewAction(intent.cardId) { card ->
                    val title = intent.title.trim()
                    if (title.isEmpty()) return@reviewAction false
                    val board = observeBoard(card.projectId).first() ?: return@reviewAction false
                    val column = board.columns.firstOrNull { it.kind == ColumnKind.CurrentWeek } ?: return@reviewAction false
                    addCard(column.id, title)
                    true
                }
                is Intent.DeferReviewCard -> reviewAction(intent.cardId) { card ->
                    val board = observeBoard(card.projectId).first() ?: return@reviewAction false
                    val column = board.columns.firstOrNull { it.kind == ColumnKind.Later } ?: return@reviewAction false
                    moveCard(card.id, column.id, beforeCardId = null)
                }
                is Intent.KeepReviewCard -> state().reviewableCard(intent.cardId)?.let { dispatch(Message.ReviewKept(intent.cardId)) }
                Intent.Retry -> subscribeGroups()
            }
        }

        private fun reviewAction(cardId: CardId, action: suspend (MyWeekCard) -> Boolean) {
            if (cardId in state().reviewBusyCardIds) return
            val card = state().reviewableCard(cardId) ?: return
            dispatch(Message.ReviewStarted(cardId))
            scope.launch {
                val ok = try { action(card) }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { false }
                dispatch(Message.ReviewFinished(cardId, failed = !ok))
            }
        }

        private fun subscribeGroups() {
            groupsJob?.cancel()
            dispatch(Message.Loading)
            groupsJob = scope.launch {
                try { observeMyWeek().collect { dispatch(Message.Loaded(it)) } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { dispatch(Message.Failed) }
            }
        }

        private fun setDone(cardId: CardId, isDone: Boolean) {
            if (cardId in state().savingStatuses) return
            dispatch(Message.StatusSaving(cardId))
            scope.launch {
                val ok = try { setCardDone(cardId, isDone) }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { false }
                dispatch(Message.StatusDone(cardId, failed = !ok))
            }
        }
    }

    private object ReducerImpl : Reducer<State, Message> {
        override fun State.reduce(msg: Message): State = when (msg) {
            Message.Loading -> copy(loading = groups.isEmpty(), error = false)
            is Message.Loaded -> copy(groups = msg.groups, loading = false, error = false).keepSelection()
            Message.Failed -> copy(loading = false, error = true)
            is Message.Week -> copy(week = msg.week)
            is Message.Forecast -> copy(forecast = msg.forecast)
            is Message.WeeklyTarget -> copy(weeklyTarget = msg.value)
            is Message.Filter -> copy(hideCompleted = msg.value, expanded = if (hideCompleted != msg.value) emptySet() else expanded).keepSelection()
            is Message.FilterBusy -> copy(filterBusy = msg.busy)
            is Message.Selected -> copy(selectedCardId = msg.cardId)
            is Message.ProjectToggled -> copy(collapsedProjects = if (msg.projectId in collapsedProjects) collapsedProjects - msg.projectId else collapsedProjects + msg.projectId).keepSelection()
            is Message.Toggled -> copy(expanded = if (msg.projectId in expanded) expanded - msg.projectId else expanded + msg.projectId).keepSelection()
            is Message.StatusSaving -> copy(savingStatuses = savingStatuses + msg.cardId, statusFailures = statusFailures - msg.cardId)
            is Message.StatusDone -> copy(savingStatuses = savingStatuses - msg.cardId,
                statusFailures = if (msg.failed) statusFailures + msg.cardId else statusFailures - msg.cardId)
            is Message.ReviewStarted -> copy(reviewBusyCardIds = reviewBusyCardIds + msg.cardId,
                reviewFailureCardIds = reviewFailureCardIds - msg.cardId)
            is Message.ReviewFinished -> copy(reviewBusyCardIds = reviewBusyCardIds - msg.cardId,
                reviewFailureCardIds = if (msg.failed) reviewFailureCardIds + msg.cardId else reviewFailureCardIds - msg.cardId)
            is Message.ReviewKept -> copy(reviewKeptCardIds = reviewKeptCardIds + msg.cardId,
                reviewFailureCardIds = reviewFailureCardIds - msg.cardId)
            Message.ClockTick -> copy(clockTick = clockTick + 1)
        }

        /** Выбор снимается, если карточка ушла из видимых строк. */
        private fun State.keepSelection(): State =
            if (selectedCardId != null && visibleCards.none { it.id == selectedCardId }) copy(selectedCardId = null) else this
    }
}
