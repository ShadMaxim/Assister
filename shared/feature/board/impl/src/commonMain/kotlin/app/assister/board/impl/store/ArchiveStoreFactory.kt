package app.assister.board.impl.store

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.usecase.DeleteArchivedProjectUseCase
import app.assister.domain.api.usecase.ObserveArchivedProjectsUseCase
import app.assister.domain.api.usecase.RestoreProjectUseCase
import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

interface ArchiveStore : Store<ArchiveStore.Intent, ArchiveStore.State, Nothing> {
    sealed interface Intent {
        data class Restore(val id: ProjectId) : Intent
        data class RequestDelete(val id: ProjectId) : Intent
        data object CancelDelete : Intent
        data object ConfirmDelete : Intent
    }
    data class State(val projects: List<Project>? = null, val restoring: Set<ProjectId> = emptySet(), val error: Boolean = false, val deleteTarget: Project? = null, val deleting: Boolean = false, val deleteError: Boolean = false)
}

@Inject
class ArchiveStoreFactory(
    private val storeFactory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val observeArchived: ObserveArchivedProjectsUseCase,
    private val restoreProject: RestoreProjectUseCase,
    private val deleteProject: DeleteArchivedProjectUseCase,
) {
    fun create(): ArchiveStore = object : ArchiveStore,
        Store<ArchiveStore.Intent, ArchiveStore.State, Nothing> by storeFactory.create(
            name = "ArchiveStore",
            initialState = ArchiveStore.State(),
            bootstrapper = SimpleBootstrapper(Unit),
            executorFactory = ::Executor,
            reducer = ReducerImpl,
        ) {}

    private sealed interface Message {
        data class DeleteRequested(val project: Project?) : Message
        data object DeleteStarted : Message
        data class DeleteFinished(val success: Boolean) : Message
        data class Loaded(val projects: List<Project>) : Message
        data class Started(val id: ProjectId) : Message
        data class Finished(val id: ProjectId, val failed: Boolean) : Message
    }
    private inner class Executor : CoroutineExecutor<ArchiveStore.Intent, Unit, ArchiveStore.State, Message, Nothing>(dispatchers.main + kotlinx.coroutines.SupervisorJob(dispatchers.profileJob)) {
        override fun executeAction(action: Unit) { scope.launch { observeArchived().collect { dispatch(Message.Loaded(it)) } } }
        override fun executeIntent(intent: ArchiveStore.Intent) {
            when (intent) {
                is ArchiveStore.Intent.RequestDelete -> if (!state().deleting && intent.id !in state().restoring) {
                    dispatch(Message.DeleteRequested(state().projects?.firstOrNull { it.id == intent.id }))
                }
                ArchiveStore.Intent.CancelDelete -> if (!state().deleting) dispatch(Message.DeleteRequested(null))
                ArchiveStore.Intent.ConfirmDelete -> {
                    val target = state().deleteTarget
                    if (target != null && !state().deleting) {
                        dispatch(Message.DeleteStarted)
                        scope.launch {
                            try { dispatch(Message.DeleteFinished(deleteProject(target.id))) }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { dispatch(Message.DeleteFinished(false)) }
                        }
                    }
                }
                is ArchiveStore.Intent.Restore -> if (intent.id !in state().restoring && !state().deleting && state().deleteTarget?.id != intent.id) {
                    dispatch(Message.Started(intent.id))
                    scope.launch {
                        try { restoreProject(intent.id); dispatch(Message.Finished(intent.id, false)) }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { dispatch(Message.Finished(intent.id, true)) }
                    }
                }
            }
        }
    }
    private object ReducerImpl : Reducer<ArchiveStore.State, Message> {
        override fun ArchiveStore.State.reduce(msg: Message): ArchiveStore.State = when (msg) {
            is Message.DeleteRequested -> copy(deleteTarget = msg.project, deleteError = false)
            Message.DeleteStarted -> copy(deleting = true, deleteError = false)
            is Message.DeleteFinished -> copy(deleting = false, deleteTarget = if (msg.success) null else deleteTarget, deleteError = !msg.success)
            is Message.Loaded -> copy(projects = msg.projects)
            is Message.Started -> copy(restoring = restoring + msg.id, error = false)
            is Message.Finished -> copy(restoring = restoring - msg.id, error = msg.failed)
        }
    }
}
