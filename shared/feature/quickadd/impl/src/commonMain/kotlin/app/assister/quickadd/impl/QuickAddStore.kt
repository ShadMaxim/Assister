package app.assister.quickadd.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.command.CardCandidate
import app.assister.domain.api.command.CommandCompletionResult
import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.CommandExecutionRequest
import app.assister.domain.api.command.CommandExecutionResult
import app.assister.domain.api.command.CommandInputMode
import app.assister.domain.api.command.CommandMatches
import app.assister.domain.api.command.CommandParseResult
import app.assister.domain.api.command.CommandToken
import app.assister.domain.api.command.ConfirmCommandCompletionUseCase
import app.assister.domain.api.command.DeadlineResolution
import app.assister.domain.api.command.ExecuteCommandUseCase
import app.assister.domain.api.command.HighlightCommandUseCase
import app.assister.domain.api.command.MatchCommandUseCase
import app.assister.domain.api.command.ParseCommandUseCase
import app.assister.domain.api.command.PlannedWeek
import app.assister.domain.api.command.ResolveCommandDatesUseCase
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.quickadd.api.QuickAddChipKind
import app.assister.quickadd.api.QuickAddIntent
import app.assister.quickadd.api.QuickAddResult
import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal interface QuickAddStore : Store<QuickAddIntent, QuickAddStore.State, QuickAddStore.Label> {
    /** Ручной выбор в чипе перекрывает то, что распознано из текста. */
    sealed interface ProjectChoice {
        data object Inbox : ProjectChoice
        data class Project(val id: ProjectId, val name: String) : ProjectChoice
    }

    data class Option(val id: String?, val label: String, val selected: Boolean)

    /** Назначение для чипов: считается по тексту, ручному выбору и данным проектов. */
    data class Preview(
        val kind: Kind = Kind.Card,
        val projectLabel: String = INBOX,
        val projects: List<Option> = emptyList(),
        val columnLabel: String? = null,
        val columns: List<Option> = emptyList(),
        val deadlineLabel: String = NO_DEADLINE,
        val deadlineDraft: String = "",
        val issue: String? = null,
    ) {
        enum class Kind { Card, Column, Project, Complete }
    }

    data class State(
        val text: String = "",
        val tokens: List<CommandToken> = emptyList(),
        val projectChoice: ProjectChoice? = null,
        val columnChoice: String? = null,
        val deadlineChoice: String? = null,
        val preview: Preview = Preview(),
        val expanded: QuickAddChipKind? = null,
        val error: String? = null,
        val candidates: List<CardCandidate> = emptyList(),
        val result: QuickAddResult? = null,
        val submitting: Boolean = false,
    )

    sealed interface Label {
        data object Close : Label
    }

    companion object {
        const val INBOX = "Входящие"
        const val NO_DEADLINE = "не задан"
    }
}

@Inject
class QuickAddStoreFactory(
    private val storeFactory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val parse: ParseCommandUseCase,
    private val highlight: HighlightCommandUseCase,
    private val dates: ResolveCommandDatesUseCase,
    private val match: MatchCommandUseCase,
    private val execute: ExecuteCommandUseCase,
    private val confirmCompletion: ConfirmCommandCompletionUseCase,
    private val observeProjects: ObserveProjectsUseCase,
    private val observeBoard: ObserveBoardUseCase,
    private val undoAction: UndoActionUseCase,
) {
    internal fun create(activeProjectId: ProjectId?): QuickAddStore = object : QuickAddStore,
        Store<QuickAddIntent, QuickAddStore.State, QuickAddStore.Label> by storeFactory.create(
            name = "QuickAddStore",
            initialState = QuickAddStore.State(),
            bootstrapper = null,
            executorFactory = { Executor(activeProjectId) },
            reducer = ReducerImpl,
        ) {}

    private sealed interface Message {
        data class Edited(val state: QuickAddStore.State) : Message
        data class PreviewLoaded(val tokens: List<CommandToken>, val preview: QuickAddStore.Preview, val text: String) : Message
        data class Expanded(val kind: QuickAddChipKind?) : Message
        data class Choice(val project: QuickAddStore.ProjectChoice?, val column: String?, val deadline: String?) : Message
        data class Failed(val error: String, val expand: QuickAddChipKind? = null) : Message
        data class Candidates(val cards: List<CardCandidate>) : Message
        data class Submitting(val value: Boolean) : Message
        data class Added(val result: QuickAddResult) : Message
        data class ResultChanged(val result: QuickAddResult) : Message
    }

    private inner class Executor(private val activeProjectId: ProjectId?) :
        CoroutineExecutor<QuickAddIntent, Nothing, QuickAddStore.State, Message, QuickAddStore.Label>(dispatchers.main + kotlinx.coroutines.SupervisorJob(dispatchers.profileJob)) {
        private var previewJob: Job? = null
        private var closeTimer: Job? = null

        init { scope.launch { refresh() } }

        override fun executeIntent(intent: QuickAddIntent) {
            val current = state()
            if (current.submitting) return
            when (intent) {
                is QuickAddIntent.EditText -> if (current.result == null && intent.text != current.text) {
                    dispatch(Message.Edited(current.copy(text = intent.text, error = null, candidates = emptyList())))
                    refresh()
                }
                is QuickAddIntent.ToggleChip -> dispatch(Message.Expanded(intent.kind.takeIf { it != current.expanded }))
                is QuickAddIntent.ChooseProject -> {
                    val choice = intent.projectId
                        ?.let { id -> current.preview.projects.firstOrNull { it.id == id } }
                        ?.let { QuickAddStore.ProjectChoice.Project(ProjectId(it.id!!), it.label) }
                        ?: QuickAddStore.ProjectChoice.Inbox.takeIf { intent.projectId == null }
                        ?: return
                    // Колонка прежнего проекта не подходит новому.
                    dispatch(Message.Choice(choice, null, current.deadlineChoice))
                    dispatch(Message.Expanded(null))
                    refresh()
                }
                is QuickAddIntent.ChooseColumn -> {
                    val title = current.preview.columns.firstOrNull { it.id == intent.columnId }?.label ?: return
                    dispatch(Message.Choice(current.projectChoice, title, current.deadlineChoice))
                    dispatch(Message.Expanded(null))
                    refresh()
                }
                is QuickAddIntent.EditDeadline -> {
                    dispatch(Message.Choice(current.projectChoice, current.columnChoice, intent.text))
                    refresh()
                }
                is QuickAddIntent.ConfirmCompletion -> confirm(intent.cardId, current)
                QuickAddIntent.Submit -> if (current.result == null) submit(current)
                is QuickAddIntent.Undo -> if (current.result?.undoId == intent.id) undo(intent.id, current.result)
                QuickAddIntent.Dismiss -> close()
            }
        }

        private fun close() {
            closeTimer?.cancel()
            publish(QuickAddStore.Label.Close)
        }

        private fun refresh() {
            previewJob?.cancel()
            previewJob = scope.launch {
                val snapshot = state()
                val loaded = try {
                    withContext(dispatchers.default) { loadPreview(snapshot) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return@launch
                }
                dispatch(Message.PreviewLoaded(highlight(snapshot.text), loaded, snapshot.text))
            }
        }

        private fun draftOf(text: String): CommandDraft? = when (val parsed = parse(text, CommandInputMode.QuickAdd)) {
            is CommandParseResult.Parsed -> parsed.draft
            is CommandParseResult.Incomplete -> parsed.draft
            CommandParseResult.Empty -> CommandDraft.AddCard(null)
            is CommandParseResult.ArchiveProject, CommandParseResult.Unsupported, is CommandParseResult.Invalid -> null
        }

        /** Черновик с учётом ручного выбора и проект, который надо считать активным. */
        private fun effective(draft: CommandDraft, state: QuickAddStore.State): Pair<CommandDraft, ProjectId?> {
            val choice = state.projectChoice
            val active = if (choice == QuickAddStore.ProjectChoice.Inbox) null else activeProjectId
            val project = (choice as? QuickAddStore.ProjectChoice.Project)?.name
            return when (draft) {
                is CommandDraft.AddCard -> {
                    val moved = when {
                        choice == QuickAddStore.ProjectChoice.Inbox -> draft.copy(project = null, possibleProject = null, column = null)
                        project != null -> draft.copy(project = project, possibleProject = null)
                        else -> draft
                    }
                    moved.copy(
                        column = state.columnChoice ?: moved.column,
                        deadlineExpression = state.deadlineChoice?.trim()?.takeIf(String::isNotEmpty) ?: moved.deadlineExpression,
                    ) to active
                }
                is CommandDraft.CreateColumn -> when {
                    project != null -> draft.copy(project = project, possibleProject = null)
                    else -> draft
                } to active
                is CommandDraft.CreateProject -> draft to null
                is CommandDraft.CompleteCard -> draft to active
            }
        }

        private suspend fun loadPreview(state: QuickAddStore.State): QuickAddStore.Preview {
            val projects = observeProjects().first().filter { it.archivedAt == null }
            val draft = draftOf(state.text) ?: CommandDraft.AddCard(null)
            if (draft is CommandDraft.CreateProject) return QuickAddStore.Preview(kind = QuickAddStore.Preview.Kind.Project)
            if (draft is CommandDraft.CompleteCard) return QuickAddStore.Preview(kind = QuickAddStore.Preview.Kind.Complete)
            val (effective, active) = effective(draft, state)
            val matched = match(effective, active)
            val issues = mutableListOf<String>()

            val selectedProject = when (val found = matched.projects) {
                is CommandMatches.Found -> found.candidates.singleOrNull()
                is CommandMatches.NoMatch -> { issues += "Проект «${found.query}» не найден"; null }
                CommandMatches.NotRequested -> null
            }
            val ambiguousProject = (matched.projects as? CommandMatches.Found)?.candidates.orEmpty().size > 1
            val projectLabel = when {
                selectedProject != null -> selectedProject.name
                ambiguousProject -> "Выбрать…"
                matched.projects is CommandMatches.NoMatch -> (matched.projects as CommandMatches.NoMatch).query
                else -> QuickAddStore.INBOX
            }
            val options = listOf(QuickAddStore.Option(null, QuickAddStore.INBOX, selectedProject == null && !ambiguousProject &&
                matched.projects !is CommandMatches.NoMatch)) +
                projects.map { QuickAddStore.Option(it.id.value, it.name, it.id == selectedProject?.id) }
            if (ambiguousProject) issues += "Есть несколько проектов с таким названием — выберите проект"

            if (effective is CommandDraft.CreateColumn) {
                return QuickAddStore.Preview(QuickAddStore.Preview.Kind.Column, projectLabel, options, issue = issues.firstOrNull())
            }
            effective as CommandDraft.AddCard
            var columnLabel: String? = null
            var columns = emptyList<QuickAddStore.Option>()
            if (selectedProject != null) {
                val board = observeBoard(selectedProject.id).first()
                val chosen = when (val found = matched.columns) {
                    is CommandMatches.Found -> found.candidates.singleOrNull()?.id
                    is CommandMatches.NoMatch -> { issues += "Колонка «${found.query}» не найдена"; null }
                    CommandMatches.NotRequested -> {
                        val kind = if (effective.plannedWeek == PlannedWeek.Next) ColumnKind.NextWeek else ColumnKind.CurrentWeek
                        board?.columns?.firstOrNull { it.kind == kind }?.id
                    }
                }
                if ((matched.columns as? CommandMatches.Found)?.candidates.orEmpty().size > 1) {
                    columnLabel = "Выбрать…"
                    issues += "Есть несколько колонок с таким названием — выберите колонку"
                }
                columns = board?.columns.orEmpty().map { QuickAddStore.Option(it.id.value, it.title, it.id == chosen) }
                columnLabel = columnLabel ?: columns.firstOrNull { it.selected }?.label ?: (matched.columns as? CommandMatches.NoMatch)?.query
            }

            val resolved = dates(effective)
            val deadlineLabel = when (val deadline = resolved.deadline) {
                DeadlineResolution.None -> QuickAddStore.NO_DEADLINE
                is DeadlineResolution.Date -> formatChipDate(deadline.value) + (deadline.time?.let { " ${it.toString().take(5)}" } ?: "")
                is DeadlineResolution.Ambiguous -> {
                    issues += "Уточните дату: ${deadline.options.joinToString(" или ") { formatChipDate(it) }}"
                    "уточнить"
                }
                is DeadlineResolution.Invalid -> { issues += "Не удалось разобрать дату «${deadline.expression}»"; deadline.expression }
            }
            return QuickAddStore.Preview(
                projectLabel = projectLabel,
                projects = options,
                columnLabel = columnLabel,
                columns = columns,
                deadlineLabel = deadlineLabel,
                deadlineDraft = effective.deadlineExpression.orEmpty(),
                issue = issues.firstOrNull(),
            )
        }

        private fun submit(current: QuickAddStore.State) {
            val draft = when (val parsed = parse(current.text, CommandInputMode.QuickAdd)) {
                CommandParseResult.Empty -> return
                is CommandParseResult.ArchiveProject, CommandParseResult.Unsupported, is CommandParseResult.Invalid -> return fail(UNCLEAR)
                is CommandParseResult.Incomplete -> return fail("Введите название")
                is CommandParseResult.Parsed -> parsed.draft
            }
            val (effective, active) = effective(draft, current)
            dispatch(Message.Submitting(true))
            scope.launch {
                val result = try {
                    execute(CommandExecutionRequest(effective, active, CardSource.Manual))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    dispatch(Message.Submitting(false))
                    return@launch fail("Не удалось добавить. Попробуйте ещё раз.")
                }
                dispatch(Message.Submitting(false))
                when (result) {
                    is CommandExecutionResult.CardCreated -> added(
                        QuickAddResult("Добавлено «${effective.title.orEmpty()}»", destination(result.projectName, result.columnName), result.undoId),
                    )
                    is CommandExecutionResult.ProjectCreated -> added(QuickAddResult("Проект «${result.name}» создан", "", undoId = null))
                    is CommandExecutionResult.ProjectExists -> fail("Проект «${result.name}» уже существует")
                    is CommandExecutionResult.ColumnCreated -> added(
                        QuickAddResult("Колонка «${result.columnName}» создана", result.projectName, undoId = null),
                    )
                    is CommandExecutionResult.NeedsProject -> fail("Выберите проект для колонки", QuickAddChipKind.Project)
                    is CommandExecutionResult.NeedsProjectSelection -> fail("Выберите проект", QuickAddChipKind.Project)
                    is CommandExecutionResult.NeedsColumnSelection -> fail("Выберите колонку", QuickAddChipKind.Column)
                    is CommandExecutionResult.NeedsDeadlineSelection -> fail(
                        "Уточните дату: ${result.options.joinToString(" или ") { formatChipDate(it) }}", QuickAddChipKind.Deadline,
                    )
                    is CommandExecutionResult.NoMatch -> fail(
                        if (result.query.isBlank()) UNCLEAR else "Не нашёл «${result.query}»",
                    )
                    is CommandExecutionResult.InvalidDeadline -> fail("Не удалось разобрать дату «${result.expression}»", QuickAddChipKind.Deadline)
                    is CommandExecutionResult.RequiresConfirmation -> dispatch(Message.Candidates(result.candidates))
                }
            }
        }

        private fun confirm(cardId: String, current: QuickAddStore.State) {
            val candidate = current.candidates.firstOrNull { it.id.value == cardId } ?: return
            dispatch(Message.Submitting(true))
            scope.launch {
                val outcome = try {
                    confirmCompletion(CardId(cardId), true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    dispatch(Message.Submitting(false))
                    return@launch fail("Не удалось отметить. Попробуйте ещё раз.")
                }
                dispatch(Message.Submitting(false))
                when (outcome) {
                    is CommandCompletionResult.Applied -> added(
                        QuickAddResult("Выполнено «${candidate.title}»", destination(candidate.projectName, candidate.columnTitle), outcome.undoId),
                    )
                    CommandCompletionResult.CandidateUnavailable -> {
                        dispatch(Message.Candidates(current.candidates.filterNot { it.id.value == cardId }))
                        fail("Карточка больше недоступна")
                    }
                }
            }
        }

        private fun undo(id: Long, result: QuickAddResult) {
            dispatch(Message.ResultChanged(result.copy(busy = true)))
            scope.launch {
                val outcome = try {
                    undoAction(id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                when (outcome) {
                    UndoResult.Applied, UndoResult.AlreadyUndone ->
                        dispatch(Message.ResultChanged(QuickAddResult("Отменено", null, undoId = null, undone = true)))
                    else -> dispatch(Message.ResultChanged(result.copy(busy = false)))
                }
                startCloseTimer()
            }
        }

        private fun added(result: QuickAddResult) {
            dispatch(Message.Added(result))
            startCloseTimer()
        }

        private fun startCloseTimer() {
            closeTimer?.cancel()
            closeTimer = scope.launch {
                delay(CLOSE_DELAY_MS)
                publish(QuickAddStore.Label.Close)
            }
        }

        private fun fail(error: String, expand: QuickAddChipKind? = null) = dispatch(Message.Failed(error, expand))
    }

    private object ReducerImpl : Reducer<QuickAddStore.State, Message> {
        override fun QuickAddStore.State.reduce(msg: Message): QuickAddStore.State = when (msg) {
            is Message.Edited -> msg.state
            // Результат расчёта для устаревшего текста не показываем.
            is Message.PreviewLoaded -> if (msg.text == text) copy(tokens = msg.tokens, preview = msg.preview) else this
            is Message.Expanded -> copy(expanded = msg.kind)
            is Message.Choice -> copy(projectChoice = msg.project, columnChoice = msg.column, deadlineChoice = msg.deadline, error = null)
            is Message.Failed -> copy(error = msg.error, expanded = msg.expand ?: expanded)
            is Message.Candidates -> copy(candidates = msg.cards, error = null)
            is Message.Submitting -> copy(submitting = msg.value, error = if (msg.value) null else error)
            is Message.Added -> copy(result = msg.result, candidates = emptyList(), error = null, expanded = null)
            is Message.ResultChanged -> copy(result = msg.result)
        }
    }

    private companion object {
        const val UNCLEAR = "Не понял команду — поправьте текст"
        const val CLOSE_DELAY_MS = 6_000L
    }
}

private fun destination(project: String?, column: String?): String =
    listOfNotNull(project ?: QuickAddStore.INBOX, column).joinToString(" · ")
