package app.assister.search.impl

import app.assister.domain.api.command.CommandInputMode
import app.assister.domain.api.command.CommandParseResult
import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.ParseCommandUseCase
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.time.formatCardDeadline
import app.assister.core.time.parseCardDeadlineInput
import app.assister.core.time.formatCardDeadlineInput
import app.assister.core.time.CardDeadlineInput
import app.assister.domain.api.model.SearchHit
import app.assister.domain.api.model.SearchQuery
import app.assister.domain.api.model.SearchResult
import app.assister.domain.api.model.SearchTarget
import app.assister.domain.api.model.UndoAction
import app.assister.domain.api.model.UndoKind
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.usecase.MoveCardUseCase
import app.assister.domain.api.usecase.SearchUseCase
import app.assister.domain.api.usecase.SetCardDeadlineUseCase
import app.assister.domain.api.usecase.SetCardDoneUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.search.api.SearchCommand
import app.assister.search.api.SearchIntent
import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal interface SearchStore : Store<SearchIntent, SearchStore.State, SearchTarget> {
    data class State(
        val query: SearchQuery = SearchQuery(""),
        val textCommand: String? = null,
        val loading: Boolean = false,
        val failed: Boolean = false,
        val result: SearchResult = SearchResult(emptyList()),
        val selectedIndex: Int = 0,
        val deadline: Deadline? = null,
        val saving: Boolean = false,
        val actionError: String? = null,
        val undo: UndoAction? = null,
    ) {
        val selected: SearchHit? get() = result.hits.getOrNull(selectedIndex)
    }

    data class Deadline(val card: SearchHit.CardHit, val draft: String, val invalid: Boolean = false)
}

internal val SearchHit.key: String
    get() = when (this) {
        is SearchHit.ProjectHit -> "project:${projectId.value}"
        is SearchHit.CardHit -> "card:${cardId.value}"
    }

internal val SearchHit.CardHit.canEditDeadline: Boolean get() = !isArchived && target is SearchTarget.Board

@Inject
class SearchStoreFactory(
    private val storeFactory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val search: SearchUseCase,
    private val moveCard: MoveCardUseCase,
    private val setCardDeadline: SetCardDeadlineUseCase,
    private val setCardDone: SetCardDoneUseCase,
    private val undoAction: UndoActionUseCase,
    private val parse: ParseCommandUseCase,
) {
    internal fun create(projectId: app.assister.domain.api.model.ProjectId? = null): SearchStore = object : SearchStore,
        Store<SearchIntent, SearchStore.State, SearchTarget> by storeFactory.create(
            name = "SearchStore",
            initialState = SearchStore.State(query = SearchQuery("", projectId = projectId)),
            executorFactory = ::Executor,
            reducer = ReducerImpl,
        ) {}

    private sealed interface Message {
        data class QueryChanged(val query: SearchQuery, val textCommand: String?) : Message
        data class ResultsLoaded(val result: SearchResult?) : Message
        data class Selected(val index: Int) : Message
        data class DeadlineChanged(val editor: SearchStore.Deadline?) : Message
        data object Saving : Message
        data class Saved(val result: SearchResult?, val error: String?, val closeDeadline: Boolean) : Message
        data class UndoChanged(val action: UndoAction?) : Message
    }

    private inner class Executor :
        CoroutineExecutor<SearchIntent, Nothing, SearchStore.State, Message, SearchTarget>(dispatchers.main + kotlinx.coroutines.SupervisorJob(dispatchers.profileJob)) {
        private var searchJob: Job? = null
        private var undoTimer: Job? = null

        override fun executeIntent(intent: SearchIntent) {
            val current = state()
            if (current.saving) return
            val editor = current.deadline
            if (editor != null) {
                when (intent) {
                    is SearchIntent.EditDeadline -> dispatch(Message.DeadlineChanged(editor.copy(draft = intent.text, invalid = false)))
                    is SearchIntent.SaveDeadline -> saveDeadline(editor, intent.clear)
                    SearchIntent.CancelDeadline -> dispatch(Message.DeadlineChanged(null))
                    else -> Unit
                }
                return
            }
            val hits = current.result.hits
            when (intent) {
                is SearchIntent.EditQuery -> if (intent.text != current.query.text) {
                    request(current.query.copy(text = intent.text), debounce = true)
                }
                SearchIntent.EditTextCommand, SearchIntent.Dismiss -> Unit
                SearchIntent.ToggleArchive -> request(current.query.copy(includeArchive = !current.query.includeArchive))
                SearchIntent.ToggleActive -> request(current.query.copy(includeActive = !current.query.includeActive))
                SearchIntent.Retry -> if (current.failed) request(current.query)
                is SearchIntent.MoveSelection -> if (hits.isNotEmpty()) {
                    dispatch(Message.Selected((current.selectedIndex + intent.offset).coerceIn(hits.indices)))
                }
                SearchIntent.OpenSelection -> current.selected?.let { publish(it.target) }
                is SearchIntent.SelectItem -> hits.indexOfFirst { it.key == intent.id }.takeIf { it >= 0 }?.let { dispatch(Message.Selected(it)) }
                is SearchIntent.OpenItem -> hits.firstOrNull { it.key == intent.id }?.let { publish(it.target) }
                is SearchIntent.RunCommand -> current.selected?.takeIf { it.key == intent.id }?.let { runCommand(it, intent.command) }
                is SearchIntent.Undo -> if (!current.loading && current.undo?.id == intent.id) undo(intent.id)
                is SearchIntent.EditDeadline, is SearchIntent.SaveDeadline, SearchIntent.CancelDeadline -> Unit
            }
        }

        private fun runCommand(hit: SearchHit, command: SearchCommand) {
            if (command == SearchCommand.Open) {
                publish(hit.target)
                return
            }
            if (hit !is SearchHit.CardHit || hit.isArchived) return
            if (hit.isDone && command != SearchCommand.ToggleDone) return
            when (command) {
                SearchCommand.ToggleDone -> mutate {
                    val done = !hit.isDone
                    val change = setCardDone.withUndo(hit.cardId, done) ?: return@mutate "Карточка больше недоступна."
                    change.undoId?.let { showUndo(UndoAction(it, hit.cardId, UndoKind.Status, hit.title, done = done)) }
                    null
                }
                SearchCommand.MoveNext -> {
                    val target = hit.nextColumn ?: return
                    if (hit.target !is SearchTarget.Board) return
                    mutate {
                        val change = moveCard.withUndo(hit.cardId, target.columnId, null, requireNextColumn = true)
                            ?: return@mutate "Карточка или следующая колонка изменились."
                        change.undoId?.let {
                            showUndo(UndoAction(it, hit.cardId, UndoKind.Move, hit.title, hit.projectName.orEmpty(), target.title))
                        }
                        null
                    }
                }
                SearchCommand.EditDeadline -> if (hit.canEditDeadline) {
                    dispatch(Message.DeadlineChanged(SearchStore.Deadline(hit, hit.deadline?.let { formatCardDeadlineInput(CardDeadlineInput(it, hit.deadlineTime)) }.orEmpty())))
                }
                SearchCommand.Open -> Unit
            }
        }

        private fun saveDeadline(editor: SearchStore.Deadline, clear: Boolean) {
            if (clear && editor.card.deadline == null) return
            val deadline = if (clear) null else parseCardDeadlineInput(editor.draft)
            if (!clear && deadline == null) {
                dispatch(Message.DeadlineChanged(editor.copy(invalid = true)))
                return
            }
            mutate(closeDeadline = true) {
                if (setCardDeadline.withTime(editor.card.cardId, deadline?.date, deadline?.time)) null else "Карточка больше недоступна."
            }
        }

        private fun undo(id: Long) {
            mutate {
                when (val result = undoAction(id)) {
                    UndoResult.Applied, UndoResult.AlreadyUndone -> {
                        dispatch(Message.UndoChanged(null))
                        null
                    }
                    is UndoResult.Conflict -> result.reason
                    is UndoResult.Unavailable -> result.reason
                }
            }
        }

        private fun mutate(closeDeadline: Boolean = false, action: suspend () -> String?) {
            val query = state().query
            dispatch(Message.Saving)
            scope.launch {
                val error = try {
                    action()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    val text = "Не удалось выполнить действие. Попробуйте ещё раз."
                    val refreshed = load(query)
                    dispatch(Message.Saved(refreshed, text, closeDeadline = false))
                    return@launch
                }
                dispatch(Message.Saved(load(query), error, closeDeadline))
            }
        }

        private fun showUndo(action: UndoAction) {
            undoTimer?.cancel()
            dispatch(Message.UndoChanged(action))
            undoTimer = scope.launch {
                delay(8_000)
                if (state().undo?.id == action.id) dispatch(Message.UndoChanged(null))
            }
        }

        private fun request(query: SearchQuery, debounce: Boolean = false) {
            searchJob?.cancel()
            val parsed = parse(query.text, CommandInputMode.Explicit)
            val draft = when (parsed) {
                is CommandParseResult.Parsed -> parsed.draft
                is CommandParseResult.Incomplete -> parsed.draft
                else -> null
            }
            val command = when (draft) {
                is CommandDraft.AddCard -> "Добавить карточку"
                is CommandDraft.CompleteCard -> "Отметить карточку выполненной"
                is CommandDraft.CreateProject -> "Создать проект"
                is CommandDraft.CreateColumn -> "Создать колонку"
                null -> if (parsed is CommandParseResult.Invalid) "Исправить команду" else null
            }
            dispatch(Message.QueryChanged(query, command))
            if (query.text.isBlank() || command != null) return
            searchJob = scope.launch {
                if (debounce) delay(150)
                val result = load(query)
                ensureActive()
                dispatch(Message.ResultsLoaded(result))
            }
        }

        private suspend fun load(query: SearchQuery): SearchResult? = try {
            if (query.text.isBlank()) SearchResult(emptyList()) else withContext(dispatchers.default) { search(query) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private object ReducerImpl : Reducer<SearchStore.State, Message> {
        override fun SearchStore.State.reduce(msg: Message): SearchStore.State = when (msg) {
            is Message.QueryChanged -> copy(
                query = msg.query,
                textCommand = msg.textCommand,
                loading = msg.query.text.isNotBlank() && msg.textCommand == null,
                failed = false,
                result = SearchResult(emptyList()),
                selectedIndex = 0,
                actionError = null,
            )
            is Message.ResultsLoaded -> applyResults(msg.result)
            is Message.Selected -> copy(selectedIndex = msg.index, actionError = null)
            is Message.DeadlineChanged -> copy(deadline = msg.editor, actionError = null)
            Message.Saving -> copy(saving = true, actionError = null)
            is Message.Saved -> applyResults(msg.result).copy(
                saving = false,
                actionError = msg.error,
                deadline = deadline?.takeIf { !msg.closeDeadline },
            )
            is Message.UndoChanged -> copy(undo = msg.action)
        }

        private fun SearchStore.State.applyResults(loaded: SearchResult?): SearchStore.State {
            val next = loaded ?: SearchResult(emptyList())
            val selectedId = selected?.key
            val index = next.hits.indexOfFirst { it.key == selectedId }.takeIf { it >= 0 }
                ?: selectedIndex.coerceAtMost(next.hits.lastIndex.coerceAtLeast(0))
            return copy(result = next, selectedIndex = index, loading = false, failed = loaded == null)
        }
    }
}
