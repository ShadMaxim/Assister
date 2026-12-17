package app.assister.voice.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.speech.*
import app.assister.core.time.formatCardDeadline
import app.assister.domain.api.command.*
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.usecase.ArchiveProjectUseCase
import app.assister.domain.api.usecase.ObserveBoardUseCase
import app.assister.domain.api.usecase.ObserveProjectsUseCase
import app.assister.domain.api.usecase.UndoActionUseCase
import app.assister.domain.api.usecase.ObserveSpeechContextEnabledUseCase
import app.assister.voice.api.*
import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import dev.zacsweers.metro.Inject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Inject
class VoiceInputUseCase(private val recognizer: SpeechRecognizer) {
    suspend fun capabilities() = recognizer.capabilities("ru-RU")
    suspend fun requestPermissions() = recognizer.requestPermissions()
    fun start(scope: CoroutineScope, mode: SpeechMode, contextualStrings: List<String>) = recognizer.start(scope, "ru-RU", mode, contextualStrings)
}

internal interface VoiceStore : Store<VoiceIntent, VoiceStore.State, VoiceStore.Label> {
    enum class FinishAction { Edit, AutoAdd, Submit, WaitSilence }
    data class ArchiveTarget(val id: ProjectId, val name: String, val count: Int)
    data class State(
        val archiveTarget: ArchiveTarget? = null,
        val ui: VoiceUiState = VoiceUiState(),
        val mode: SpeechMode? = null,
        val finishAction: FinishAction = FinishAction.Edit,
        val candidates: List<CardCandidate> = emptyList(),
        val undoId: Long? = null,
    )
    sealed interface Label {
        data object Close : Label
        data class TextInput(val text: String = "") : Label
    }
}

@Inject
class VoiceStoreFactory(
    private val storeFactory: StoreFactory,
    private val dispatchers: AppDispatchers,
    private val voice: VoiceInputUseCase,
    private val parse: ParseCommandUseCase,
    private val highlight: HighlightCommandUseCase,
    private val match: MatchCommandUseCase,
    private val dates: ResolveCommandDatesUseCase,
    private val observeBoard: ObserveBoardUseCase,
    private val execute: ExecuteCommandUseCase,
    private val confirmCompletion: ConfirmCommandCompletionUseCase,
    private val undoAction: UndoActionUseCase,
    private val speechContextEnabled: ObserveSpeechContextEnabledUseCase,
    private val observeProjects: ObserveProjectsUseCase,
    private val archiveProject: ArchiveProjectUseCase,
) {
    private val batchParser = VoiceBatchParser(parse)
    internal fun create(activeProjectId: ProjectId? = null, target: VoiceInputTarget = VoiceInputTarget.Command, initialText: String = ""): VoiceStore = object : VoiceStore,
        Store<VoiceIntent, VoiceStore.State, VoiceStore.Label> by storeFactory.create(
            name = "VoiceStore", initialState = VoiceStore.State(ui = VoiceUiState(text = initialText, target = target, title = if (target == VoiceInputTarget.Comment) "Диктовка комментария" else "Проверяем голосовой ввод…")), executorFactory = { Executor(activeProjectId, target) }, reducer = ReducerImpl,
        ) {}

    private sealed interface Message {
        data class Update(val state: VoiceStore.State) : Message
        data class Preview(val text: String, val fields: List<VoiceField>, val tokens: List<VoiceToken>) : Message
    }
    private inner class Executor(private val activeProjectId: ProjectId?, private val target: VoiceInputTarget) :
        CoroutineExecutor<VoiceIntent, Nothing, VoiceStore.State, Message, VoiceStore.Label>(dispatchers.main + kotlinx.coroutines.SupervisorJob(dispatchers.profileJob)) {
        private var recognitionJob: Job? = null
        private var session: SpeechSession? = null
        private var pauseJob: Job? = null
        private var previewJob: Job? = null
        private var batchDrafts: Map<Int, CommandDraft.AddCard> = emptyMap()
        init { scope.launch { checkAvailability() } }

        private fun update(ui: VoiceUiState, mode: SpeechMode? = state().mode) = dispatch(Message.Update(state().copy(ui = ui, mode = mode)))
        private fun unavailable(detail: String) {
            val ui = state().ui
            if (ui.namingProject) {
                update(ui.copy(stage = VoiceStage.Editing, title = "Как назвать проект?", detail = "$detail Введите название вручную."))
            } else {
                update(ui.copy(stage = VoiceStage.Unavailable, title = "Голосовой ввод недоступен", detail = detail))
            }
        }
        private suspend fun checkAvailability() {
            try {
                val caps = voice.capabilities()
                if (!caps.canBegin) return unavailable("Распознавание ru-RU сейчас недоступно. Можно ввести команду текстом.")
                if (caps.microphonePermission == SpeechPermission.Denied || caps.microphonePermission == SpeechPermission.Restricted)
                    return unavailable("Нет доступа к микрофону. Измените разрешение в системных настройках.")
                if (caps.speechPermission == SpeechPermission.Denied || caps.speechPermission == SpeechPermission.Restricted)
                    return unavailable("Нет доступа к распознаванию речи. Измените разрешение в системных настройках.")
                val mode = if (caps.onDeviceSupported) SpeechMode.OnDevice else SpeechMode.NetworkAllowed
                val detail = if (mode == SpeechMode.OnDevice) "ru-RU · распознавание на устройстве" else "Локальный режим ru-RU недоступен. Распознавание может использовать сеть."
                update(VoiceUiState(VoiceStage.Ready, "Голосовая команда", detail), mode)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { unavailable("Не удалось проверить доступность речи.") }
        }

        override fun executeIntent(intent: VoiceIntent) {
            val current = state()
            when (intent) {
                VoiceIntent.Begin -> if (current.ui.stage in setOf(VoiceStage.Ready, VoiceStage.Editing, VoiceStage.Result)) begin(requireNotNull(current.mode))
                VoiceIntent.Stop -> if (current.ui.stage == VoiceStage.Listening) finish(VoiceStore.FinishAction.Edit)
                VoiceIntent.Edit -> if (current.ui.stage == VoiceStage.Listening || current.ui.stage == VoiceStage.Finishing || current.ui.stage == VoiceStage.Candidates) edit()
                is VoiceIntent.EditText -> if (current.ui.stage == VoiceStage.Editing) changeText(intent.text)
                VoiceIntent.Submit -> when (current.ui.stage) {
                    VoiceStage.Listening -> finish(VoiceStore.FinishAction.Submit)
                    VoiceStage.Editing -> submit()
                    VoiceStage.Candidates -> confirm()
                    else -> Unit
                }
                is VoiceIntent.SelectCandidate -> if (current.ui.stage == VoiceStage.Candidates && current.candidates.any { it.id.value == intent.id })
                    update(current.ui.copy(selectedCandidateId = intent.id))
                is VoiceIntent.ToggleBatchRow -> if (current.ui.stage == VoiceStage.Editing) {
                    update(current.ui.copy(batchRows = current.ui.batchRows.map { row ->
                        if (row.id == intent.id) row.copy(selected = !row.selected) else row
                    }.toImmutableList()))
                }
                is VoiceIntent.EditBatchRow -> if (current.ui.stage == VoiceStage.Editing) {
                    update(current.ui.copy(batchRows = current.ui.batchRows.map { row ->
                        if (row.id == intent.id) row.copy(title = intent.title, project = intent.project, column = intent.column) else row
                    }.toImmutableList()))
                }
                VoiceIntent.Confirm -> when (current.ui.stage) {
                    VoiceStage.Candidates -> confirm()
                    VoiceStage.ArchiveConfirmation -> current.archiveTarget?.let { requestArchive(it.name, it) }
                    else -> Unit
                }
                VoiceIntent.Undo -> if (current.ui.stage == VoiceStage.Result && current.undoId != null) undo(current.undoId)
                VoiceIntent.TextInput -> if (current.ui.stage != VoiceStage.Submitting) { stopSession(); publish(VoiceStore.Label.TextInput(current.ui.text)) }
                VoiceIntent.Dismiss -> if (current.ui.stage != VoiceStage.Submitting) { stopSession(); publish(VoiceStore.Label.Close) }
            }
        }

        private fun begin(mode: SpeechMode) {
            val ui = VoiceUiState(VoiceStage.Requesting, "Проверяем разрешения…", target = target, namingProject = state().ui.namingProject)
            stopSession()
            previewJob?.cancel()
            batchDrafts = emptyMap()
            dispatch(Message.Update(VoiceStore.State(ui = ui, mode = mode)))
            recognitionJob = scope.launch {
                try {
                    val permissions = voice.requestPermissions()
                    if (permissions.microphone != SpeechPermission.Granted || permissions.speech != SpeechPermission.Granted) {
                        val reason = if (permissions.microphone != SpeechPermission.Granted) "Нет доступа к микрофону." else "Нет доступа к распознаванию речи."
                        unavailable("$reason Разрешение можно изменить в системных настройках."); return@launch
                    }
                    val caps = voice.capabilities()
                    if (!caps.localeSupported || !caps.available || mode == SpeechMode.OnDevice && !caps.onDeviceSupported) {
                        unavailable("Распознавание ru-RU сейчас недоступно. Можно ввести команду текстом."); return@launch
                    }
                    val context = if (speechContextEnabled().first()) contextStrings(activeProjectId) else emptyList()
                    val active = voice.start(scope, mode, context)
                    session = active
                    active.state.collect { value ->
                        when (value) {
                            SpeechState.Starting -> if (state().ui.stage == VoiceStage.Requesting) update(state().ui.copy(stage = VoiceStage.Requesting, title = "Запускаем микрофон…", detail = ""))
                            SpeechState.Listening -> if (state().ui.stage == VoiceStage.Requesting) update(state().ui.copy(stage = VoiceStage.Listening, title = "Слушаю…", detail = modeLabel(mode)))
                            is SpeechState.Partial -> {
                                if (state().ui.stage == VoiceStage.Requesting) update(state().ui.copy(stage = VoiceStage.Listening, title = "Слушаю…", detail = modeLabel(mode)))
                                partial(value.text)
                            }
                            SpeechState.Finishing -> if (state().ui.stage == VoiceStage.Listening) update(state().ui.copy(stage = VoiceStage.Finishing, title = "Распознаём речь…"))
                            is SpeechState.Success -> finalText(value.text)
                            is SpeechState.Error -> if (state().ui.stage in listOf(VoiceStage.Requesting, VoiceStage.Listening, VoiceStage.Finishing)) { pauseJob?.cancel(); session = null; unavailable(value.message) }
                            SpeechState.Cancelled -> Unit
                        }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { unavailable("Не удалось запустить голосовой ввод.") }
            }
        }

        private suspend fun contextStrings(activeProjectId: ProjectId?): List<String> {
            val projects = observeProjects().first().filter { it.archivedAt == null }
            val ordered = projects.sortedWith(compareByDescending<app.assister.domain.api.model.Project> { it.id == activeProjectId })
            return buildList {
                ordered.forEach { project ->
                    add(project.name)
                    observeBoard(project.id).first()?.columns.orEmpty().forEach { column ->
                        column.cards.filterNot { it.isDone }.forEach { add(it.title) }
                    }
                }
            }.map(String::trim).filter(String::isNotBlank).distinct()
        }

        private fun partial(text: String) {
            if (state().ui.stage != VoiceStage.Listening || text == state().ui.text) return
            changeText(text)
            pauseJob?.cancel()
            if (text.isNotBlank()) pauseJob = scope.launch {
                delay(PAUSE_MS)
                if (state().ui.stage == VoiceStage.Listening && state().ui.text == text) finish(VoiceStore.FinishAction.AutoAdd)
            }
        }

        private fun finish(action: VoiceStore.FinishAction) {
            if (state().ui.stage != VoiceStage.Listening) return
            pauseJob?.cancel()
            dispatch(Message.Update(state().copy(ui = state().ui.copy(stage = VoiceStage.Finishing, title = "Распознаём речь…"), finishAction = action)))
            session?.stop()
        }

        private fun finalText(text: String) {
            val current = state()
            if (current.ui.stage != VoiceStage.Requesting && current.ui.stage != VoiceStage.Listening && current.ui.stage != VoiceStage.Finishing) return
            if (current.finishAction == VoiceStore.FinishAction.WaitSilence) return
            pauseJob?.cancel(); session = null
            if (current.ui.stage == VoiceStage.Listening || current.ui.stage == VoiceStage.Requesting) {
                // Движок может завершить распознавание сам до таймера. Всё равно ждём согласованную паузу.
                dispatch(Message.Update(current.copy(ui = current.ui.copy(stage = VoiceStage.Finishing, title = "Распознаём речь…", text = text), finishAction = VoiceStore.FinishAction.WaitSilence)))
                refreshPreview(text)
                pauseJob = scope.launch {
                    delay(PAUSE_MS)
                    if (state().ui.stage == VoiceStage.Finishing && state().finishAction == VoiceStore.FinishAction.WaitSilence) settleFinal(text, VoiceStore.FinishAction.AutoAdd)
                }
            } else settleFinal(text, current.finishAction)
        }
        private fun settleFinal(text: String, action: VoiceStore.FinishAction) {
            if (target == VoiceInputTarget.Comment) {
                publish(VoiceStore.Label.TextInput(text))
                publish(VoiceStore.Label.Close)
                return
            }
            if (state().ui.namingProject) {
                update(state().ui.copy(stage = VoiceStage.Editing, title = "Название проекта", detail = "Проверьте название и нажмите «Создать».", text = text.trim().trimEnd('.', '!', '?')))
                return
            }
            update(state().ui.copy(stage = VoiceStage.Editing, title = "Голосовая команда", detail = "Проверьте текст команды.", text = text))
            setBatchPreview(text)
            refreshPreview(text)
            val parsed = parse(text, CommandInputMode.Explicit)
            val isBatch = state().ui.batchRows.isNotEmpty()
            if (parsed is CommandParseResult.ArchiveProject) return requestArchive(parsed.name)
            if (!isBatch && parsed !is CommandParseResult.Parsed) {
                explain(parsed)
                return
            }
            if (action == VoiceStore.FinishAction.Submit || !isBatch && action == VoiceStore.FinishAction.AutoAdd && parsed is CommandParseResult.Parsed && parsed.draft is CommandDraft.AddCard) submit()
            else if (action == VoiceStore.FinishAction.AutoAdd && parsed is CommandParseResult.Parsed && parsed.draft is CommandDraft.CompleteCard) submit()
        }

        private fun edit() {
            stopSession()
            update(state().ui.copy(stage = VoiceStage.Editing, title = "Изменить команду", detail = "Проверьте текст перед выполнением.", candidates = kotlinx.collections.immutable.persistentListOf(), selectedCandidateId = null))
            refreshPreview(state().ui.text)
        }
        private fun stopSession() { pauseJob?.cancel(); recognitionJob?.cancel(); session?.cancel(); session = null }
        private fun changeText(text: String) {
            if (state().ui.namingProject) {
                update(state().ui.copy(text = text, detail = "Назовите или введите название проекта."))
                return
            }
            update(state().ui.copy(text = text, detail = if (state().ui.stage == VoiceStage.Editing) "Проверьте текст перед выполнением." else state().ui.detail))
            if (state().ui.stage == VoiceStage.Editing) setBatchPreview(text)
            refreshPreview(text)
        }
        private fun setBatchPreview(text: String) {
            val parsed = parse(text, CommandInputMode.Explicit)
            val rows = if (parsed is CommandParseResult.ArchiveProject || (parsed is CommandParseResult.Parsed && parsed.draft is CommandDraft.CreateProject)) emptyList() else batchParser.parse(text)
            batchDrafts = rows.mapNotNull { row -> row.draft?.let { row.id to it } }.toMap()
            val uiRows = rows.map { row ->
                app.assister.voice.api.VoiceBatchUiRow(
                    id = row.id,
                    text = row.text,
                    title = row.title,
                    project = row.project,
                    column = row.column,
                    selected = row.selected,
                    error = row.error,
                )
            }
            if (uiRows.size <= 1) batchDrafts = emptyMap()
            update(state().ui.copy(batchRows = if (uiRows.size > 1) uiRows.toImmutableList() else kotlinx.collections.immutable.persistentListOf()))
        }
        private fun refreshPreview(text: String) {
            if (state().ui.namingProject) return
            previewJob?.cancel()
            previewJob = scope.launch {
                val tokens = highlight(text).map { VoiceToken(if (it.kind == CommandTokenKind.Project) VoiceTokenKind.Project else VoiceTokenKind.Date, it.start, it.end) }
                val fields = try { withContext(dispatchers.default) { preview(text) } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { emptyList() }
                dispatch(Message.Preview(text, fields, tokens))
            }
        }
        private suspend fun preview(text: String): List<VoiceField> {
            val parsed = parse(text, CommandInputMode.Explicit)
            val draft = when (parsed) { is CommandParseResult.Parsed -> parsed.draft; is CommandParseResult.Incomplete -> parsed.draft; else -> return emptyList() }
            val matched = match(draft, activeProjectId)
            val effective = matched.draft
            return buildList {
                add(VoiceField("действие", when (effective) { is CommandDraft.AddCard -> "Добавить карточку"; is CommandDraft.CompleteCard -> "Отметить выполненной"; is CommandDraft.CreateColumn -> "Создать колонку"; is CommandDraft.CreateProject -> "Создать проект" }))
                effective.title?.let { add(VoiceField("заголовок", it)) }
                val projects = (matched.projects as? CommandMatches.Found)?.candidates.orEmpty()
                val project = projects.singleOrNull()
                val projectName = when { project != null -> project.name; projects.size > 1 -> "Уточнить проект"; matched.projects is CommandMatches.NoMatch -> (matched.projects as CommandMatches.NoMatch).query; else -> when (effective) { is CommandDraft.AddCard -> "Входящие"; is CommandDraft.CompleteCard -> "Все проекты и Входящие"; is CommandDraft.CreateColumn -> "Уточнить проект"; is CommandDraft.CreateProject -> null } }
                if (projectName != null) add(VoiceField("проект", projectName))
                if (effective is CommandDraft.AddCard) {
                    val columns = (matched.columns as? CommandMatches.Found)?.candidates.orEmpty()
                    val column = columns.singleOrNull()?.title ?: if (columns.size > 1) "Уточнить колонку" else if (matched.columns is CommandMatches.NoMatch) (matched.columns as CommandMatches.NoMatch).query else if (project != null) {
                        val kind = if (effective.plannedWeek == PlannedWeek.Next) ColumnKind.NextWeek else ColumnKind.CurrentWeek
                        observeBoard(project.id).first()?.columns?.firstOrNull { it.kind == kind }?.title
                    } else null
                    column?.let { add(VoiceField("колонка", it)) }
                    when (val deadline = dates(effective).deadline) {
                        is DeadlineResolution.Date -> add(VoiceField("дедлайн", formatCardDeadline(deadline.value)))
                        is DeadlineResolution.Ambiguous -> add(VoiceField("дедлайн", "Уточнить дату"))
                        is DeadlineResolution.Invalid -> add(VoiceField("дедлайн", deadline.expression))
                        DeadlineResolution.None -> Unit
                    }
                }
            }
        }

        private fun explain(parsed: CommandParseResult) {
            if (parsed is CommandParseResult.Incomplete && parsed.draft is CommandDraft.CreateProject) {
                previewJob?.cancel()
                update(VoiceUiState(VoiceStage.Editing, "Как назвать проект?", "Введите название или нажмите «Сказать».", namingProject = true))
                return
            }
            val hint = when (parsed) {
                CommandParseResult.Empty -> "Команда пустая. Например, «Добавь купить молоко»."
                CommandParseResult.Unsupported -> "Неизвестное действие. Начните с «Добавь», «Создай проект», «Создай колонку» или «Заверши»."
                is CommandParseResult.Incomplete -> when (parsed.draft) {
                    is CommandDraft.CreateColumn -> "Укажите название колонки. Например, «Создай колонку Идеи в проекте Работа»."
                    is CommandDraft.CompleteCard -> "Какую задачу завершить? Например, «Закрой купить молоко»."
                    else -> "Укажите название задачи. Например, «Добавь купить молоко»."
                }
                is CommandParseResult.Invalid -> {
                    val argument = when (parsed.argument) {
                        CommandArgument.Project -> "проект"
                        CommandArgument.Column -> "колонка"
                        CommandArgument.PlannedWeek -> "неделя"
                        CommandArgument.Deadline -> "срок"
                        null -> "параметр"
                    }
                    when (parsed.reason) {
                        CommandSyntaxError.UnclosedQuote -> "Закройте кавычки. Например, «Добавь “Купить молоко”»."
                        CommandSyntaxError.MissingArgument -> "Не задан параметр «$argument». Пример — «Добавь отчёт в проект Работа до пятницы»."
                        CommandSyntaxError.RepeatedArgument -> "Параметр «$argument» повторяется. Оставьте одно значение."
                        CommandSyntaxError.ArgumentNotSupported -> "Эта команда не принимает параметр «$argument». Уберите его."
                        CommandSyntaxError.UnexpectedText -> "Лишний текст после недели. Например, «Добавь отчёт на следующую неделю»."
                    }
                }
                is CommandParseResult.ArchiveProject -> return requestArchive(parsed.name)
                is CommandParseResult.Parsed -> return
            }
            update(state().ui.copy(detail = hint))
        }

        private fun requestArchive(name: String, confirmed: VoiceStore.ArchiveTarget? = null) {
            if (name.isBlank()) return clarify("Укажите название проекта. Например, «Перемести проект Работа в архив».")
            previewJob?.cancel()
            val ui = VoiceUiState(VoiceStage.Submitting, "Проверяем проект…", text = state().ui.text)
            dispatch(Message.Update(VoiceStore.State(ui = ui, mode = state().mode)))
            scope.launch {
                try {
                    val matches = observeProjects().first().filter {
                        it.archivedAt == null && it.name.equals(name, ignoreCase = true)
                    }
                    if (matches.isEmpty()) return@launch clarify("Активный проект «$name» не найден. Проверьте название.")
                    val project = matches.singleOrNull()
                        ?: return@launch clarify("Есть несколько проектов «$name». Выберите нужный в списке проектов.")
                    val board = observeBoard(project.id).first()
                    if (board == null || board.project.archivedAt != null || board.project.name != project.name) {
                        return@launch clarify("Проект изменился. Проверьте название и повторите команду.")
                    }
                    val target = VoiceStore.ArchiveTarget(project.id, project.name, board.columns.sumOf { it.cards.size })
                    if (confirmed != null) {
                        if (target != confirmed) return@launch clarify("Проект изменился. Повторите команду для проверки.")
                        archiveProject(target.id)
                        result("Проект «${target.name}» в архиве", "Восстановить его можно в разделе «Архив проектов».", null)
                        return@launch
                    }
                    val prompt = ui.copy(
                        stage = VoiceStage.ArchiveConfirmation,
                        title = "Переместить проект в архив?",
                        detail = "Проект «${target.name}». Задач на доске — ${target.count}. Все данные сохранятся. Проект можно восстановить.",
                    )
                    dispatch(Message.Update(state().copy(ui = prompt, archiveTarget = target)))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    clarify("Не удалось проверить или архивировать проект. Проверьте список проектов.")
                }
            }
        }

        private fun submit() {
            if (state().ui.stage != VoiceStage.Editing) return
            if (state().ui.batchRows.isNotEmpty()) {
                submitBatch()
                return
            }
            val ui = state().ui
            val draft = if (ui.namingProject) {
                val name = ui.text.trim()
                if (name.isBlank()) return update(ui.copy(detail = "Введите название проекта, например «Работа»."))
                CommandDraft.CreateProject(name)
            } else {
                val parsed = parse(ui.text, CommandInputMode.Explicit)
                if (parsed !is CommandParseResult.Parsed) return explain(parsed)
                parsed.draft
            }
            update(state().ui.copy(stage = VoiceStage.Submitting, title = "Выполняем команду…", detail = ""))
            scope.launch {
                val result = try { execute(CommandExecutionRequest(draft, activeProjectId, CardSource.Voice)) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { update(state().ui.copy(stage = VoiceStage.Editing, title = "Голосовая команда", detail = "Не удалось выполнить команду.")); return@launch }
                when (result) {
                    is CommandExecutionResult.CardCreated -> result("Добавлено «${draft.title.orEmpty()}»", listOfNotNull(result.projectName ?: "Входящие", result.columnName).joinToString(" · "), result.undoId)
                    is CommandExecutionResult.ProjectCreated -> result("Проект «${result.name}» создан", "Откройте его в списке проектов.", null)
                    is CommandExecutionResult.ProjectExists -> update(state().ui.copy(stage = VoiceStage.Editing, title = "Проект уже существует", detail = "Выберите другое название вместо «${result.name}»."))
                    is CommandExecutionResult.ColumnCreated -> result("Колонка «${result.columnName}» создана", result.projectName, null)
                    is CommandExecutionResult.RequiresConfirmation -> {
                        val items = result.candidates.map { VoiceCandidate(it.id.value, it.title, listOfNotNull(it.projectName ?: "Входящие", it.columnTitle).joinToString(" · ")) }.toImmutableList()
                        val selected = items.singleOrNull()?.id
                        val ui = state().ui.copy(
                            stage = VoiceStage.Candidates,
                            title = if (selected == null) "Какую задачу завершить?" else "Завершить задачу?",
                            detail = if (selected == null) "Выберите задачу и подтвердите действие." else "Проверьте задачу и нажмите «Подтвердить».",
                            candidates = items,
                            selectedCandidateId = selected,
                        )
                        dispatch(Message.Update(state().copy(ui = ui, candidates = result.candidates)))
                    }
                    is CommandExecutionResult.NeedsProject -> clarify("Укажите проект. Например, «Создай колонку Идеи в проекте Работа».")
                    is CommandExecutionResult.NeedsProjectSelection -> clarify("Есть несколько проектов. Уточните название после «в проекте».")
                    is CommandExecutionResult.NeedsColumnSelection -> clarify("Есть несколько колонок. Уточните название после «в колонку».")
                    is CommandExecutionResult.NeedsDeadlineSelection -> clarify("Дата неоднозначна. Укажите день и месяц, например «до 5 декабря».")
                    is CommandExecutionResult.NoMatch -> update(state().ui.copy(stage = VoiceStage.Editing, title = "Совпадение не найдено", detail = "Не найдено «${result.query}». Проверьте точное название и проект."))
                    is CommandExecutionResult.InvalidDeadline -> update(state().ui.copy(stage = VoiceStage.Editing, title = "Уточните дату", detail = "Не удалось разобрать дату «${result.expression}». Скажите «до пятницы»."))
                }
            }
        }

        private fun clarify(detail: String) {
            update(state().ui.copy(stage = VoiceStage.Editing, title = "Уточните команду", detail = detail))
        }

        private fun submitBatch() {
            val rows = state().ui.batchRows.filter { it.selected }
            if (rows.isEmpty()) {
                update(state().ui.copy(detail = "Выберите хотя бы одну строку."))
                return
            }
            val invalid = rows.firstOrNull { it.error != null || it.title.isBlank() }
            if (invalid != null) {
                update(state().ui.copy(detail = "Исправьте строки с ошибками перед сохранением."))
                return
            }
            update(state().ui.copy(stage = VoiceStage.Submitting, title = "Добавляем карточки…", detail = ""))
            scope.launch {
                var created = 0
                for (row in rows) {
                    val result = try {
                        execute(CommandExecutionRequest(row.toDraft(), activeProjectId, CardSource.Voice))
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { null }
                    if (result is CommandExecutionResult.CardCreated) created++ else {
                        update(state().ui.copy(stage = VoiceStage.Editing, title = "Уточните строки", detail = "Не удалось добавить «${row.title}»."))
                        return@launch
                    }
                }
                result("Добавлено карточек: $created", "Выбранные строки сохранены", null)
            }
        }

        private fun app.assister.voice.api.VoiceBatchUiRow.toDraft(): CommandDraft.AddCard {
            val original = batchDrafts[id]
            return (original ?: CommandDraft.AddCard(title = title)).copy(
            title = title.trim(),
            project = project.trim().takeIf(String::isNotEmpty),
            column = column.trim().takeIf(String::isNotEmpty),
            )
        }

        private fun confirm() {
            val current = state()
            val candidate = current.candidates.firstOrNull { it.id.value == current.ui.selectedCandidateId } ?: return
            update(current.ui.copy(stage = VoiceStage.Submitting, title = "Отмечаем карточку…"))
            scope.launch {
                val outcome = try { confirmCompletion(CardId(candidate.id.value), true) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { update(state().ui.copy(stage = VoiceStage.Candidates, title = "Не удалось отметить карточку", detail = "Попробуйте ещё раз.")); return@launch }
                when (outcome) {
                    is CommandCompletionResult.Applied -> result("Выполнено «${candidate.title}»", listOfNotNull(candidate.projectName ?: "Входящие", candidate.columnTitle).joinToString(" · "), outcome.undoId)
                    CommandCompletionResult.CandidateUnavailable -> {
                        val left = current.candidates.filterNot { it.id == candidate.id }
                        dispatch(Message.Update(state().copy(ui = current.ui.copy(stage = VoiceStage.Candidates, title = "Карточка больше недоступна", detail = "Выберите другую карточку или измените команду.", selectedCandidateId = null, candidates = current.ui.candidates.filterNot { it.id == candidate.id.value }.toImmutableList()), candidates = left)))
                    }
                }
            }
        }
        private fun result(title: String, detail: String, undoId: Long?) {
            dispatch(Message.Update(state().copy(ui = state().ui.copy(stage = VoiceStage.Result, namingProject = false, title = title, detail = detail, canUndo = undoId != null), undoId = undoId)))
        }
        private fun undo(id: Long) {
            update(state().ui.copy(stage = VoiceStage.Submitting, title = "Отменяем…"))
            scope.launch {
                val outcome = try { undoAction(id) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
                when (outcome) {
                    UndoResult.Applied, UndoResult.AlreadyUndone -> result("Отменено", "", null)
                    else -> result("Не удалось отменить", "Попробуйте ещё раз.", id)
                }
            }
        }
    }
    private object ReducerImpl : Reducer<VoiceStore.State, Message> {
        override fun VoiceStore.State.reduce(msg: Message): VoiceStore.State = when (msg) {
            is Message.Update -> msg.state
            is Message.Preview -> if (ui.text == msg.text) copy(ui = ui.copy(fields = msg.fields.toImmutableList(), tokens = msg.tokens.toImmutableList())) else this
        }
    }
    private companion object { const val PAUSE_MS = 2_000L }
}

private fun modeLabel(mode: SpeechMode) = if (mode == SpeechMode.OnDevice) "ru-RU · на устройстве" else "ru-RU · может использовать сеть"
