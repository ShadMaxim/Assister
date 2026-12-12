package app.assister.search.impl

import app.assister.board.api.ProjectColor
import app.assister.board.api.UndoNoticeItem
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.consumeLabels
import app.assister.core.decompose.mapStateIn
import app.assister.core.time.formatCardDeadline
import app.assister.core.time.formatWeekDates
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.SearchHit
import app.assister.domain.api.model.SearchTarget
import app.assister.domain.api.model.UndoKind
import app.assister.search.api.SearchCommand
import app.assister.search.api.SearchCommandItem
import app.assister.search.api.SearchComponent
import app.assister.search.api.SearchDestination
import app.assister.search.api.SearchDeadlineEditor
import app.assister.search.api.SearchIntent
import app.assister.search.api.SearchItem
import app.assister.search.api.SearchUiState
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding
import kotlinx.collections.immutable.toImmutableList

@AssistedFactory
@ContributesBinding(AppScope::class)
interface DefaultSearchComponentFactory : SearchComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        projectId: String?,
        projectName: String?,
        onOpen: (SearchDestination) -> Unit,
        onDismiss: () -> Unit,
        onEditCommand: (String) -> Unit,
    ): DefaultSearchComponent
}

@AssistedInject
class DefaultSearchComponent(
    factory: SearchStoreFactory,
    dispatchers: AppDispatchers,
    @Assisted componentContext: ComponentContext,
    @Assisted projectId: String?,
    @Assisted private val projectName: String?,
    @Assisted onOpen: (SearchDestination) -> Unit,
    @Assisted private val onDismiss: () -> Unit,
    @Assisted private val onEditCommand: (String) -> Unit,
) : SearchComponent, ComponentContext by componentContext {
    private val store = instanceKeeper.getStore { factory.create(projectId?.let(::ProjectId)) }
    private val scope = componentScope(dispatchers)

    override val uiState = store.mapStateIn(scope) { it.toUiState().copy(projectName = projectName) }

    init {
        store.consumeLabels(scope) { target -> onOpen(target.toDestination()) }
    }

    override fun onIntent(intent: SearchIntent) {
        val state = uiState.value
        when {
            intent == SearchIntent.Dismiss -> when {
                state.saving -> Unit
                state.deadlineEditor != null -> store.accept(SearchIntent.CancelDeadline)
                else -> onDismiss()
            }
            intent == SearchIntent.EditTextCommand && state.textCommand != null -> onEditCommand(state.query)
            else -> store.accept(intent)
        }
    }
}

private fun SearchStore.State.toUiState() = SearchUiState(
    query = query.text,
    projectScoped = query.projectId != null,
    textCommand = textCommand,
    includeArchive = query.includeArchive,
    includeActive = query.includeActive,
    loading = loading,
    failed = failed,
    items = result.hits.map(SearchHit::toItem).toImmutableList(),
    selectedId = selected?.key,
    commands = selected?.commands().orEmpty().toImmutableList(),
    deadlineEditor = deadline?.let {
        SearchDeadlineEditor(it.card.title, it.draft, it.card.deadline != null, it.invalid)
    },
    saving = saving,
    actionError = actionError,
    undoNotice = undo?.let {
        val verb = when {
            it.kind == UndoKind.Move -> "Перемещено"
            it.done == false -> "Снова в работе"
            else -> "Выполнено"
        }
        val destination = if (it.kind == UndoKind.Move) "${it.projectName} · ${it.columnName}" else null
        UndoNoticeItem(it.id, "$verb «${it.cardTitle}»", destination, busy = saving || loading || deadline != null)
    },
    archiveHint = result.firstHidden?.let { hit ->
        val count = result.hiddenArchived
        val word = when {
            count % 100 in 11..14 -> "совпадений"
            count % 10 == 1 -> "совпадение"
            count % 10 in 2..4 -> "совпадения"
            else -> "совпадений"
        }
        val week = (hit as? SearchHit.CardHit)?.archivedWeekStart?.let { ", ${formatWeekDates(it, includeYear = true)}" }.orEmpty()
        "В архиве ещё $count $word — «${hit.title}»$week. Нажмите ⌥A, чтобы показать."
    },
)

private fun SearchHit.toItem(): SearchItem = when (this) {
    is SearchHit.ProjectHit -> SearchItem(
        id = key,
        title = title,
        titleMatches = titleMatches.toImmutableList(),
        metadata = if (isArchived) "Проект · Архив" else "Проект",
        projectColor = ProjectColor.valueOf(color.name),
        isProject = true,
        isDone = false,
    )
    is SearchHit.CardHit -> SearchItem(
        id = key,
        title = title,
        titleMatches = titleMatches.toImmutableList(),
        metadata = buildList {
            add(projectName ?: "Входящие")
            val week = archivedWeekStart
            when {
                week != null -> add("Архив · ${formatWeekDates(week, includeYear = true)}")
                isArchived -> add("Архив")
                else -> columnTitle?.let(::add)
            }
            deadline?.let { add("до ${formatCardDeadline(it).substringBeforeLast('.')}" + (deadlineTime?.let { time -> " ${time.toString().take(5)}" } ?: "")) }
            if (checklistTotal > 0) add("[$checklistDone/$checklistTotal]")
        }.joinToString(" · "),
        projectColor = projectColor?.let { ProjectColor.valueOf(it.name) },
        isProject = false,
        isDone = isDone,
    )
}

internal fun SearchHit.commands(): List<SearchCommandItem> = buildList {
    if (this@commands is SearchHit.CardHit && !isArchived) {
        add(SearchCommandItem(SearchCommand.ToggleDone, if (isDone) "Вернуть в работу" else "Отметить выполненной"))
        if (!isDone && canEditDeadline) {
            nextColumn?.let { add(SearchCommandItem(SearchCommand.MoveNext, "Перенести в «${it.title}»")) }
            add(SearchCommandItem(SearchCommand.EditDeadline, "Задать дедлайн"))
        }
    }
    val open = when (target) {
        is SearchTarget.Board -> if (this@commands is SearchHit.CardHit) "Открыть в проекте" else "Открыть проект"
        is SearchTarget.Inbox -> "Открыть во «Входящих»"
        else -> "Открыть в архиве"
    }
    add(SearchCommandItem(SearchCommand.Open, open))
}

internal fun SearchTarget.toDestination(): SearchDestination = when (this) {
    is SearchTarget.Board -> SearchDestination.Board(projectId.value, cardId?.value)
    is SearchTarget.WeekArchive -> SearchDestination.WeekArchive(projectId.value, projectName, weekStart.toString(), cardId.value)
    is SearchTarget.Inbox -> SearchDestination.Inbox(cardId.value)
    is SearchTarget.InboxArchive -> SearchDestination.InboxArchive(weekStart.toString(), cardId.value)
    is SearchTarget.ArchivedProjects -> SearchDestination.ArchivedProjects(projectId.value)
}
