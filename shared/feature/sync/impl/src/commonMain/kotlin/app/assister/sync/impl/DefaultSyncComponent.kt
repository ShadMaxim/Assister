package app.assister.sync.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.mapStateIn
import app.assister.core.time.AccountTimeZoneProvider
import app.assister.domain.api.model.*
import app.assister.domain.api.usecase.*
import app.assister.sync.api.*
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.core.store.*
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultSyncComponentFactory : SyncComponent.Factory {
    override fun invoke(context: ComponentContext, settings: () -> Unit): DefaultSyncComponent
}

@AssistedInject
class DefaultSyncComponent internal constructor(
    factory: SyncStoreFactory,
    monitor: MonitorAutomaticSyncUseCase,
    dispatchers: AppDispatchers,
    @Assisted context: ComponentContext,
    @Assisted private val settings: () -> Unit,
) : SyncComponent, ComponentContext by context {
    private val store = instanceKeeper.getStore { factory.create() }
    override val uiState = store.mapStateIn(componentScope(dispatchers)) { it }
    private val visible = MutableStateFlow(true)

    override fun setWindowVisible(visible: Boolean) {
        this.visible.value = visible
    }

    init {
        val active = MutableStateFlow(false)
        lifecycle.subscribe(object : Lifecycle.Callbacks {
            override fun onStart() { active.value = true }
            override fun onStop() { active.value = false }
        })
        val job = componentScope(dispatchers).launch {
            combine(active, visible) { started, shown -> started && shown }.distinctUntilChanged().collectLatest { started ->
                if (started) {
                    while (isActive) {
                        try {
                            monitor()
                            break
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            delay(10_000)
                        }
                    }
                }
            }
        }
        val handle = dispatchers.profileJob?.invokeOnCompletion { job.cancel() }
        job.invokeOnCompletion { handle?.dispose() }
    }

    override fun onIntent(intent: SyncIntent) {
        store.accept(intent)
        if (intent == SyncIntent.Settings) settings()
    }
}

internal interface SyncStore : Store<SyncIntent, SyncUiState, Nothing>

@Inject
internal class SyncStoreFactory(
    private val factory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val zone: AccountTimeZoneProvider,
    private val status: ObserveSyncStatusUseCase,
    private val changes: ObserveUnsentChangesUseCase,
    private val history: ObserveSyncHistoryUseCase,
    private val synchronize: SynchronizeUseCase,
    private val retry: RetrySyncOperationUseCase,
    private val resolve: ResolveCardConflictUseCase,
    private val setAutomatic: SetAutomaticSyncUseCase,
    private val prepareImport: PrepareProfileImportUseCase,
) {
    fun create(): SyncStore = object : SyncStore, Store<SyncIntent, SyncUiState, Nothing> by factory.create(
        name = "SyncStore",
        initialState = SyncUiState(),
        bootstrapper = SimpleBootstrapper(Unit),
        executorFactory = { Executor() },
        reducer = object : Reducer<SyncUiState, SyncUiState> {
            override fun SyncUiState.reduce(msg: SyncUiState) = msg
        },
    ) {}

    private inner class Executor : CoroutineExecutor<SyncIntent, Unit, SyncUiState, SyncUiState, Nothing>(
        dispatchers.main + SupervisorJob(dispatchers.profileJob),
    ) {
        private var latest = SyncUiState()
        private var sending = false
        private var observer: Job? = null

        override fun executeAction(action: Unit) = observe()

        private fun observe() {
            observer?.cancel()
            observer = scope.launch {
                combine(status(), changes(), history()) { profile, rows, sessions ->
                    syncUiState(profile, rows, sessions, zone.current())
                }.flowOn(dispatchers.default).catch {
                    emit(storageError())
                }.collect {
                    latest = it
                    update()
                }
            }
        }

        private fun storageError() = SyncUiState(
            label = "Ошибка локального хранилища",
            tone = SyncTone.Error,
            detail = "Не удалось обновить сведения об обмене. Проверьте очередь перед повтором.",
            sendLabel = "Обновить статус",
            refreshOnly = true,
        )

        private fun update() {
            val old = state()
            val selected = old.selected ?: latest.changes.firstOrNull {
                !sending && (it.week?.seen == false || (it.conflict?.seen == false && it.conflict?.text != null))
            }
            val current = latest.copy(
                importBusy = old.importBusy,
                preview = old.preview.takeIf { latest.canImport },
                importMessage = old.importMessage.takeIf { latest.canImport },
                open = old.open,
                history = old.history,
                selected = selected,
                resolving = old.resolving,
                confirmInbox = old.confirmInbox,
                conflictError = old.conflictError,
            )
            dispatch(if (sending) current.copy(
                busy = true,
                label = "Синхронизация · в очереди ${current.changes.size}",
                tone = SyncTone.Waiting,
                detail = "Идёт обмен с сервером. Окно можно закрыть.") else current)
        }

        private fun finish(create: Boolean, move: Boolean? = null) {
            val item = state().selected ?: return
            if (state().resolving || (create && item.conflict?.created != false)) return
            val action = when {
                move != null && item.week == null -> return
                move == true -> ConflictAction.Move(requireNotNull(item.week).monday)
                move == false -> ConflictAction.CancelMove
                !create -> ConflictAction.Close
                state().confirmInbox -> ConflictAction.CreateInInbox
                else -> ConflictAction.Create
            }
            dispatch(state().copy(resolving = true, conflictError = null))
            scope.launch {
                try {
                    val result = resolve(item.id, action)
                    if (result == ConflictResult.WeekChanged) {
                        dispatch(state().copy(selected = null, resolving = false))
                        observe()
                    } else if (result == ConflictResult.ConfirmInbox) {
                        dispatch(state().copy(resolving = false, confirmInbox = true))
                    } else {
                        // Room may emit the committed row after the next dialog is selected.
                        latest = latest.copy(changes = latest.changes.filterNot { move != null && it.id == item.id }.map {
                            if (it.id != item.id) it else it.copy(week = it.week?.copy(seen = true), conflict = it.conflict?.copy(
                                seen = true, created = create || it.conflict?.created == true))
                        })
                        dispatch(state().copy(selected = null, resolving = false, confirmInbox = false))
                        update()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    dispatch(state().copy(resolving = false, conflictError = "Не удалось сохранить действие. Повторите попытку."))
                }
            }
        }

        private fun prepare(action: ImportAction) {
            if (sending || state().importBusy) return
            if (action == ImportAction.DiscardRejected) {
                if (!state().canDiscardImport) return
            } else {
                if (!state().canImport || (action == ImportAction.Preview) != (state().preview == null)) return
            }
            dispatch(state().copy(importBusy = true, importMessage = null))
            scope.launch {
                try {
                    val result = prepareImport(action)
                    val preview = (result as? ImportResult.Preview)?.let { ImportPreview(it.names, it.cards, it.weeks) }
                    val message = if (result == ImportResult.Empty) "Нет локальных проектов и карточек для переноса." else null
                    dispatch(state().copy(importBusy = false, preview = preview, importMessage = message))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    val message = "Не удалось обновить копию. Проверьте профиль и повторите попытку."
                    dispatch(state().copy(importBusy = false, preview = null, importMessage = message))
                }
            }
        }

        override fun executeIntent(intent: SyncIntent) {
            when (intent) {
                is SyncIntent.SetAutomatic -> if (latest.email != null) {
                    scope.launch {
                        try {
                            setAutomatic(intent.enabled)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            dispatch(state().copy(detail = "Не удалось сохранить настройку автообмена."))
                        }
                    }
                }
                SyncIntent.PreviewImport -> prepare(ImportAction.Preview)
                SyncIntent.DiscardRejectedImport -> prepare(ImportAction.DiscardRejected)
                SyncIntent.CancelImport -> prepare(ImportAction.Cancel)
                SyncIntent.ConfirmImport -> prepare(ImportAction.Confirm)
                is SyncIntent.DecideWeek -> if (state().selected?.id == intent.operationId) finish(false, intent.move)
                SyncIntent.DismissConflict -> finish(false)
                is SyncIntent.CreateCard -> if (state().selected?.id == intent.operationId) finish(true)
                is SyncIntent.ShowConflict -> if (!sending && state().selected == null) {
                    val item = latest.changes.find { it.id == intent.id && (it.week != null || it.conflict != null) } ?: return
                    dispatch(state().copy(selected = item))
                }
                SyncIntent.Open -> dispatch(state().copy(open = true, history = false))
                SyncIntent.History -> dispatch(state().copy(history = true))
                SyncIntent.Close, SyncIntent.Settings -> dispatch(state().copy(open = false, history = false))
                is SyncIntent.Send -> {
                    if (sending || state().importBusy || latest.sendLabel == null) return
                    if (latest.refreshOnly) return observe()
                    val id = intent.operation
                    if (id != null && latest.changes.none { it.id == id && it.retry }) return
                    sending = true
                    update()
                    scope.launch {
                        try {
                            if (id == null) synchronize() else retry(id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            latest = storageError()
                        } finally {
                            sending = false
                            if (isActive) update()
                        }
                    }
                }
            }
        }
    }
}
