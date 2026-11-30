package app.assister.root.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.ProjectId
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
    }
    data class State(
        val weeks: List<ArchivedWeek> = emptyList(),
        val selected: LocalDate? = null,
        val cards: List<ArchivedWeekCard> = emptyList(),
        val loading: Boolean = true,
        val error: Boolean = false,
    )
}

@Inject
class WeekArchiveStoreFactory(
    private val storeFactory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val observeWeeks: ObserveArchivedWeeksUseCase,
    private val observeCards: ObserveArchivedWeekCardsUseCase,
) {
    fun create(project: ProjectId, initialWeek: LocalDate?): WeekArchiveStore = object : WeekArchiveStore,
        Store<WeekArchiveStore.Intent, WeekArchiveStore.State, Nothing> by storeFactory.create(
            name = "WeekArchiveStore",
            initialState = WeekArchiveStore.State(),
            bootstrapper = SimpleBootstrapper(Unit),
            executorFactory = { Executor(project, initialWeek) },
            reducer = ReducerImpl,
        ) {}

    private sealed interface Message {
        data class Weeks(val weeks: List<ArchivedWeek>) : Message
        data class Selected(val date: LocalDate?) : Message
        data class Cards(val date: LocalDate, val cards: List<ArchivedWeekCard>) : Message
        data object Failed : Message
    }

    private inner class Executor(
        private val project: ProjectId,
        private val initialWeek: LocalDate?,
    ) : CoroutineExecutor<WeekArchiveStore.Intent, Unit, WeekArchiveStore.State, Message, Nothing>(dispatchers.main) {
        private var cardsJob: Job? = null

        override fun executeAction(action: Unit) {
            scope.launch {
                try {
                    observeWeeks(project).collect { weeks ->
                        val selected = state().selected?.takeIf { date -> weeks.any { it.start == date } }
                            ?: if (initialWeek == null) weeks.firstOrNull()?.start
                            else initialWeek.takeIf { date -> weeks.any { it.start == date } }
                        dispatch(Message.Weeks(weeks))
                        if (selected != state().selected) select(selected)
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
            }
        }

        private fun select(date: LocalDate?) {
            cardsJob?.cancel()
            dispatch(Message.Selected(date))
            if (date == null) return
            cardsJob = scope.launch {
                try { observeCards(project, date).collect { dispatch(Message.Cards(date, it)) } }
                catch (error: CancellationException) { throw error }
                catch (_: Exception) { dispatch(Message.Failed) }
            }
        }
    }

    private object ReducerImpl : Reducer<WeekArchiveStore.State, Message> {
        override fun WeekArchiveStore.State.reduce(msg: Message): WeekArchiveStore.State = when (msg) {
            is Message.Weeks -> copy(weeks = msg.weeks, loading = false, error = false)
            is Message.Selected -> copy(selected = msg.date, cards = emptyList())
            is Message.Cards -> if (selected == msg.date) copy(cards = msg.cards) else this
            Message.Failed -> copy(loading = false, error = true)
        }
    }
}
