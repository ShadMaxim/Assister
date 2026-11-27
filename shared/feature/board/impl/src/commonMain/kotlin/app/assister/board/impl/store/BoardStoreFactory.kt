package app.assister.board.impl.store

import app.assister.board.impl.store.BoardStore.Intent
import app.assister.board.impl.store.BoardStore.State
import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.usecase.AddCardUseCase
import app.assister.domain.api.usecase.AddColumnUseCase
import app.assister.domain.api.usecase.CreateProjectUseCase
import app.assister.domain.api.usecase.GetCurrentWeekUseCase
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Inject
class BoardStoreFactory(
    private val storeFactory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val getCurrentWeek: GetCurrentWeekUseCase,
    private val observeProjects: ObserveProjectsUseCase,
    private val observeBoard: ObserveBoardUseCase,
    private val createProject: CreateProjectUseCase,
    private val addColumn: AddColumnUseCase,
    private val addCard: AddCardUseCase,
    private val setCardDone: SetCardDoneUseCase,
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
        data class WeekLoaded(val week: WeekPeriod) : Message

        data class ProjectsLoaded(val projects: List<Project>) : Message

        data class ProjectSelected(val projectId: ProjectId?) : Message

        data class BoardLoaded(val board: Board?) : Message
    }

    private inner class ExecutorImpl : CoroutineExecutor<Intent, Action, State, Message, Nothing>(dispatchers.main) {

        /** Подписка на доску выбранного проекта; заменяется при смене проекта. */
        private var boardSubscription: Job? = null

        override fun executeAction(action: Action) {
            when (action) {
                Action.Start -> start()
            }
        }

        override fun executeIntent(intent: Intent) {
            when (intent) {
                is Intent.SelectProject -> if (intent.projectId != state().selectedProjectId) select(intent.projectId)
                is Intent.CreateProject -> scope.launch { select(createProject(intent.name)) }
                is Intent.AddColumn -> state().selectedProjectId?.let { projectId ->
                    scope.launch { addColumn(projectId, intent.title) }
                }
                is Intent.AddCard -> scope.launch { addCard(intent.columnId, intent.title) }
                is Intent.SetCardDone -> scope.launch { setCardDone(intent.cardId, intent.isDone) }
            }
        }

        private fun start() {
            dispatch(Message.WeekLoaded(getCurrentWeek()))
            scope.launch {
                observeProjects().collect { projects ->
                    dispatch(Message.ProjectsLoaded(projects))
                    val selected = state().selectedProjectId
                    if (selected == null || projects.none { it.id == selected }) {
                        select(projects.firstOrNull()?.id)
                    }
                }
            }
        }

        private fun select(projectId: ProjectId?) {
            dispatch(Message.ProjectSelected(projectId))
            boardSubscription?.cancel()
            if (projectId == null) {
                dispatch(Message.BoardLoaded(null))
                return
            }
            boardSubscription = scope.launch {
                observeBoard(projectId).collect { dispatch(Message.BoardLoaded(it)) }
            }
        }
    }

    private object ReducerImpl : Reducer<State, Message> {
        override fun State.reduce(msg: Message): State =
            when (msg) {
                is Message.WeekLoaded -> copy(week = msg.week)
                is Message.ProjectsLoaded -> copy(projects = msg.projects)
                is Message.ProjectSelected -> copy(selectedProjectId = msg.projectId, board = null)
                is Message.BoardLoaded -> copy(board = msg.board)
            }
    }
}
