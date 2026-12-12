package app.assister.weekarchive.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.week.ReturnArchivedCardResult
import app.assister.domain.api.usecase.ObserveArchivedProjectsUseCase
import app.assister.domain.api.usecase.ReturnArchivedCardUseCase
import app.assister.domain.api.model.week.ArchivedWeek
import app.assister.domain.api.model.week.ArchivedWeekCard
import app.assister.domain.api.usecase.ObserveArchivedWeekCardsUseCase
import app.assister.domain.api.usecase.ObserveArchivedWeeksUseCase
import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

interface WeekArchiveStore : Store<WeekArchiveStore.Intent, WeekArchiveStore.State, Nothing> {
    sealed interface Intent {
        data class Select(val date: LocalDate) : Intent
        data class Move(val offset: Int) : Intent
        data class SelectCard(val id: CardId) : Intent
        data class MoveCard(val offset: Int) : Intent
        data object ReturnCard : Intent
    }
    /** Сообщение после неудачного возврата. */
    enum class ReturnProblem { AlreadyReturned, ProjectArchived, Unavailable, Failed }
    data class State(
        val weeks: List<ArchivedWeek> = emptyList(),
        val selected: LocalDate? = null,
        val cards: List<ArchivedWeekCard> = emptyList(),
        val loading: Boolean = true,
        val error: Boolean = false,
        val selectedCard: CardId? = null,
        val pendingCard: CardId? = null,
        val projectArchived: Boolean = false,
        val returning: Boolean = false,
        val returnProblem: ReturnProblem? = null,
    )
}

@Inject
class WeekArchiveStoreFactory(
    private val storeFactory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val observeWeeks: ObserveArchivedWeeksUseCase,
    private val observeCards: ObserveArchivedWeekCardsUseCase,
    private val observeArchivedProjects: ObserveArchivedProjectsUseCase,
    private val returnCard: ReturnArchivedCardUseCase,
    private val observeInboxWeeks: app.assister.domain.api.usecase.ObserveInboxArchivedWeeksUseCase,
    private val observeInboxCards: app.assister.domain.api.usecase.ObserveInboxArchivedWeekCardsUseCase,
) {
    fun create(project: ProjectId, initialWeek: LocalDate?, initialCard: CardId? = null): WeekArchiveStore = object : WeekArchiveStore,
        Store<WeekArchiveStore.Intent, WeekArchiveStore.State, Nothing> by storeFactory.create(
            name = "WeekArchiveStore",
            initialState = WeekArchiveStore.State(),
            bootstrapper = SimpleBootstrapper(Unit),
            executorFactory = { Executor(project, initialWeek, initialCard) },
            reducer = ReducerImpl,
        ) {}

    private sealed interface Message {
        data class Weeks(val weeks: List<ArchivedWeek>) : Message
        data class Selected(val date: LocalDate?, val card: CardId?) : Message
        data class Cards(val date: LocalDate, val cards: List<ArchivedWeekCard>) : Message
        data object Failed : Message
        data class CardSelected(val id: CardId?) : Message
        data class ProjectArchived(val archived: Boolean) : Message
        data object Returning : Message
        data class ReturnFinished(val problem: WeekArchiveStore.ReturnProblem?) : Message
    }

    private inner class Executor(
        private val project: ProjectId,
        private val initialWeek: LocalDate?,
        private val initialCard: CardId?,
    ) : CoroutineExecutor<WeekArchiveStore.Intent, Unit, WeekArchiveStore.State, Message, Nothing>(dispatchers.main + kotlinx.coroutines.SupervisorJob(dispatchers.profileJob)) {
        private var cardsJob: Job? = null

        override fun executeAction(action: Unit) {
            if (project.value.isNotEmpty()) scope.launch {
                try { observeArchivedProjects().collect { projects -> dispatch(Message.ProjectArchived(projects.any { it.id == project })) } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { dispatch(Message.ProjectArchived(false)) }
            }
            scope.launch {
                try {
                    (if (project.value.isEmpty()) observeInboxWeeks() else observeWeeks(project)).collect { weeks ->
                        val selected = state().selected?.takeIf { date -> weeks.any { it.start == date } }
                            ?: if (initialWeek == null) weeks.firstOrNull()?.start
                            else initialWeek.takeIf { date -> weeks.any { it.start == date } }
                        dispatch(Message.Weeks(weeks))
                        if (selected != state().selected) select(selected, initialCard.takeIf { selected == initialWeek })
                    }
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) { dispatch(Message.Failed) }
            }
        }

        override fun executeIntent(intent: WeekArchiveStore.Intent) {
            when (intent) {
                is WeekArchiveStore.Intent.Select -> if (state().weeks.any { it.start == intent.date }) select(intent.date)
                is WeekArchiveStore.Intent.Move -> {
                    val index = state().weeks.indexOfFirst { it.start == state().selected }
                    state().weeks.getOrNull(index + intent.offset)?.let { select(it.start) }
                }
                is WeekArchiveStore.Intent.SelectCard -> if (state().cards.any { it.id == intent.id }) dispatch(Message.CardSelected(intent.id))
                is WeekArchiveStore.Intent.MoveCard -> {
                    val cards = state().cards
                    val index = cards.indexOfFirst { it.id == state().selectedCard }
                    cards.getOrNull(if (index < 0) 0 else index + intent.offset)?.let { dispatch(Message.CardSelected(it.id)) }
                }
                WeekArchiveStore.Intent.ReturnCard -> returnSelected()
            }
        }

        private fun returnSelected() {
            val current = state()
            val id = current.selectedCard ?: return
            if (current.returning) return
            if (current.projectArchived) { dispatch(Message.ReturnFinished(WeekArchiveStore.ReturnProblem.ProjectArchived)); return }
            dispatch(Message.Returning)
            scope.launch {
                val problem = try {
                    when (returnCard(id)) {
                        ReturnArchivedCardResult.Returned -> null
                        ReturnArchivedCardResult.AlreadyReturned -> WeekArchiveStore.ReturnProblem.AlreadyReturned
                        ReturnArchivedCardResult.ProjectArchived -> WeekArchiveStore.ReturnProblem.ProjectArchived
                        ReturnArchivedCardResult.Unavailable -> WeekArchiveStore.ReturnProblem.Unavailable
                    }
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) { WeekArchiveStore.ReturnProblem.Failed }
                dispatch(Message.ReturnFinished(problem))
            }
        }

        private fun select(date: LocalDate?, preferredCard: CardId? = null) {
            cardsJob?.cancel()
            dispatch(Message.Selected(date, preferredCard))
            if (date == null) return
            cardsJob = scope.launch {
                try { (if (project.value.isEmpty()) observeInboxCards(date) else observeCards(project, date)).collect { dispatch(Message.Cards(date, it)) } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { dispatch(Message.Failed) }
            }
        }
    }

    private object ReducerImpl : Reducer<WeekArchiveStore.State, Message> {
        /** Выбор сохраняется; если карточка ушла из списка, выбирается соседняя на её месте. */
        private fun keepSelection(old: List<ArchivedWeekCard>, new: List<ArchivedWeekCard>, selected: CardId?): CardId? {
            if (selected != null && new.any { it.id == selected }) return selected
            val index = old.indexOfFirst { it.id == selected }.coerceAtLeast(0)
            return new.getOrNull(index.coerceAtMost(new.lastIndex))?.id
        }

        override fun WeekArchiveStore.State.reduce(msg: Message): WeekArchiveStore.State = when (msg) {
            is Message.Weeks -> copy(weeks = msg.weeks, loading = false, error = false)
            is Message.Selected -> copy(
                selected = msg.date, cards = emptyList(), selectedCard = null, pendingCard = msg.card, returnProblem = null,
            )
            is Message.Cards -> if (selected == msg.date) copy(
                cards = msg.cards,
                selectedCard = if (pendingCard == null) keepSelection(cards, msg.cards, selectedCard)
                else pendingCard.takeIf { requested -> msg.cards.any { it.id == requested } },
                pendingCard = null,
            ) else this
            is Message.CardSelected -> copy(selectedCard = msg.id, returnProblem = null)
            is Message.ProjectArchived -> copy(projectArchived = msg.archived)
            Message.Returning -> copy(returning = true, returnProblem = null)
            is Message.ReturnFinished -> copy(returning = false, returnProblem = msg.problem)
            Message.Failed -> copy(loading = false, error = true)
        }
    }
}
