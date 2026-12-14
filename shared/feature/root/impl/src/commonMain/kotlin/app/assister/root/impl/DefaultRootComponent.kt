package app.assister.root.impl

import app.assister.board.api.ArchiveComponent
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardNavigation
import app.assister.board.api.BoardUiState
import app.assister.board.api.ProjectItem
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxIntent
import app.assister.quickadd.api.QuickAddComponent
import app.assister.quickadd.api.QuickAddIntent
import app.assister.root.api.RootComponent
import app.assister.root.api.RootComponent.Child
import app.assister.root.api.RootLayout
import app.assister.search.api.SearchComponent
import app.assister.search.api.SearchDestination
import app.assister.settings.api.SettingsComponent
import app.assister.voice.api.VoiceComponent
import app.assister.voice.api.VoiceInputTarget
import app.assister.week.api.MyWeekComponent
import app.assister.weekarchive.api.WeekArchiveComponent
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.childContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.navigate
import com.arkivanov.decompose.router.stack.pushNew
import com.arkivanov.decompose.value.Value
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding
import kotlinx.serialization.Serializable

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultRootComponentFactory : RootComponent.Factory {
    override fun invoke(componentContext: ComponentContext, layout: RootLayout): DefaultRootComponent
}

@AssistedInject
class DefaultRootComponent(
    private val settingsFactory: SettingsComponent.Factory,
    private val boardFactory: BoardComponent.Factory,
    private val archiveFactory: ArchiveComponent.Factory,
    private val weekArchiveFactory: WeekArchiveComponent.Factory,
    private val myWeekFactory: MyWeekComponent.Factory,
    inboxFactory: InboxComponent.Factory,
    searchFactory: SearchComponent.Factory,
    quickAddFactory: QuickAddComponent.Factory,
    syncFactory: app.assister.sync.api.SyncComponent.Factory,
    voiceFactory: VoiceComponent.Factory,
    @Assisted componentContext: ComponentContext,
    @Assisted private val layout: RootLayout,
) : RootComponent,
    ComponentContext by componentContext {

    private val navigation = StackNavigation<Config>()
    private val searchNavigation = SlotNavigation<SearchConfig>()
    private val quickAddNavigation = SlotNavigation<QuickAddConfig>()
    private val voiceNavigation = SlotNavigation<VoiceConfig>()

    override val search: Value<ChildSlot<*, SearchComponent>> = childSlot(
        source = searchNavigation,
        serializer = null,
        key = "search",
        handleBackButton = true,
        childFactory = { config, context -> searchFactory(context, config.projectId, config.projectName, ::openSearchResult, ::dismissSearch, ::editSearchCommand) },
    )

    override val quickAdd: Value<ChildSlot<*, QuickAddComponent>> = childSlot(
        source = quickAddNavigation,
        serializer = null,
        key = "quickAdd",
        handleBackButton = true,
        childFactory = { config, context -> quickAddFactory.create(context, config.activeProjectId, ::dismissQuickAdd) },
    )

    override val voice: Value<ChildSlot<*, VoiceComponent>> = childSlot(
        source = voiceNavigation,
        serializer = null,
        key = "voice",
        handleBackButton = true,
        childFactory = { config, context ->
            voiceFactory(context, config.activeProjectId, config.target, config.initialText, ::dismissVoice) { text ->
                dismissVoice()
                if (config.target == VoiceInputTarget.Command) openQuickAdd(config.activeProjectId, text) else config.commentCallback?.invoke(text)
            }
        },
    )

    override val sync = if (layout == RootLayout.Desktop) syncFactory(childContext("sync"), ::showSettings) else null
    override val inbox = inboxFactory(childContext(key = "inbox"), ::showInboxArchive)
    override val archive by lazy { archiveFactory(childContext(key = "archive"), ::closeArchive) }

    private val boardNavigation = object : BoardNavigation {
        override fun showProjectList() = this@DefaultRootComponent.showProjectList()
        override fun showSearch() {
            val current = stack.value.active.configuration
            val projectId = (current as? Config.ProjectBoard)?.projectId ?: activeProject()?.id
            val name = (board.uiState.value as? BoardUiState.Content)?.projects?.firstOrNull { it.id == projectId }?.name
            searchNavigation.activate(SearchConfig(projectId, name))
        }
        override fun showQuickAdd() = this@DefaultRootComponent.showQuickAdd()
        override fun showCommentVoice(initialText: String, onText: (String) -> Unit) =
            voiceNavigation.activate(VoiceConfig(null, VoiceInputTarget.Comment, initialText, onText))
    }

    // Доска создаётся первой: она всегда на дне стека, поэтому экраны проектов при создании находят её готовой.
    private lateinit var boardComponent: BoardComponent
    override val board: BoardComponent get() = boardComponent

    // Сохраняем стек при пересоздании Activity.
    override val stack: Value<ChildStack<*, Child>> = childStack(
        source = navigation,
        serializer = Config.serializer(),
        initialStack = ::homeStack,
        handleBackButton = true,
        childFactory = ::child,
    )

    init {
        // Телефонный список проектов показывает прогресс недельных колонок каждого проекта.
        if (layout == RootLayout.Mobile) board.onIntent(BoardIntent.ObserveProjectProgress)
    }

    override fun onBoardIntent(intent: BoardIntent) {
        when (intent) {
            is BoardIntent.SelectProject -> showProject(intent.projectId)
            BoardIntent.OpenProjectDialog -> {
                showProjectList()
                board.onIntent(intent)
            }
            else -> board.onIntent(intent)
        }
    }

    override fun showVoice() = voiceNavigation.activate(VoiceConfig(activeProject()?.id))
    override fun showGlobalVoice() = voiceNavigation.activate(VoiceConfig(activeProjectId = null))
    override fun dismissVoice() = voiceNavigation.dismiss()

    override fun showSearch() = searchNavigation.activate(SearchConfig(null, null))
    override fun dismissSearch() = searchNavigation.dismiss()

    override fun editSearchCommand(text: String) {
        dismissSearch()
        openQuickAdd(activeProject()?.id, text)
    }

    override fun showQuickAdd() {
        val current = stack.value.active.configuration
        val projectId = when {
            current is Config.ProjectBoard -> current.projectId
            layout == RootLayout.Desktop && current == Config.Board -> activeProject()?.id
            else -> null
        }
        openQuickAdd(projectId, text = "")
    }
    override fun showGlobalQuickAdd() = openQuickAdd(projectId = null, text = "")
    override fun dismissQuickAdd() = quickAddNavigation.dismiss()

    override fun showBoard() = navigation.navigate { listOf(Config.Board) }

    override fun showProjectList() = navigation.navigate { homeStack() }

    override fun showProject(projectId: String) = when (layout) {
        RootLayout.Desktop -> {
            board.onIntent(BoardIntent.SelectProject(projectId))
            showBoard()
        }
        // Проект выбирает сам экран проекта при создании — см. [child].
        RootLayout.Mobile -> navigation.navigate { homeStack() + Config.ProjectBoard(projectId) }
    }

    override fun openCard(projectId: String, cardId: String) {
        when (layout) {
            RootLayout.Desktop -> showBoard()
            // Экран проекта открывается поверх текущего раздела, чтобы «Назад» вернул туда, откуда пришли.
            RootLayout.Mobile -> navigation.navigate { stack -> stack.filterNot { it is Config.ProjectBoard } + Config.ProjectBoard(projectId) }
        }
        board.onIntent(BoardIntent.OpenProjectCard(projectId, cardId))
    }

    override fun showMyWeek() = navigation.navigate { listOf(Config.Board, Config.MyWeek) }

    override fun showInbox() = navigation.navigate { listOf(Config.Board, Config.Inbox) }

    override fun showInboxArchive() = navigation.navigate { listOf(Config.Board, Config.Inbox, inboxArchive(weekStart = null)) }

    override fun showArchive() = navigation.pushNew(Config.Archive())

    override fun showSettings() = navigation.navigate { stack ->
        if (stack.lastOrNull() == Config.ProjectList) homeStack() + Config.Settings else listOf(Config.Board, Config.Settings)
    }

    override fun showWeekArchive(projectId: String, projectName: String, weekStart: String?) =
        navigation.pushNew(Config.WeekArchive(projectId, projectName, weekStart))

    override fun showActiveProjectWeekArchive(weekStart: String?) {
        val project = activeProject() ?: return
        showWeekArchive(project.id, project.name, weekStart)
    }

    override fun closeWeekArchive() {
        val archive = stack.value.active.configuration as? Config.WeekArchive
        when {
            archive?.projectId == INBOX_PROJECT_ID -> showInbox()
            layout == RootLayout.Mobile -> showProjectList()
            else -> showBoard()
        }
    }

    private fun closeArchive() = if (layout == RootLayout.Mobile) showProjectList() else showBoard()

    private fun openQuickAdd(projectId: String?, text: String) {
        quickAddNavigation.activate(QuickAddConfig(projectId))
        if (text.isNotEmpty()) quickAdd.value.child?.instance?.onIntent(QuickAddIntent.EditText(text))
    }

    private fun openSearchResult(destination: SearchDestination) {
        when (destination) {
            is SearchDestination.Board -> {
                val cardId = destination.cardId
                if (cardId != null) openCard(destination.projectId, cardId) else showProject(destination.projectId)
            }
            is SearchDestination.WeekArchive -> navigation.navigate {
                listOf(Config.Board, Config.WeekArchive(destination.projectId, destination.projectName, destination.weekStart, destination.cardId))
            }
            is SearchDestination.Inbox -> {
                showInbox()
                inbox.onIntent(InboxIntent.SelectCard(destination.cardId))
            }
            is SearchDestination.InboxArchive -> navigation.navigate {
                listOf(Config.Board, Config.Inbox, inboxArchive(destination.weekStart, destination.cardId))
            }
            is SearchDestination.ArchivedProjects -> navigation.navigate { listOf(Config.Board, Config.Archive(destination.projectId)) }
        }
        dismissSearch()
    }

    private fun activeProject(): ProjectItem? = (board.uiState.value as? BoardUiState.Content)?.projects?.firstOrNull { it.isSelected }

    private fun homeStack(): List<Config> = when (layout) {
        RootLayout.Desktop -> listOf(Config.Board)
        RootLayout.Mobile -> listOf(Config.Board, Config.ProjectList)
    }

    private fun inboxArchive(weekStart: String?, cardId: String? = null) =
        Config.WeekArchive(INBOX_PROJECT_ID, "Входящие", weekStart, cardId)

    private fun child(config: Config, componentContext: ComponentContext): Child =
        when (config) {
            Config.ProjectList -> Child.ProjectList
            is Config.ProjectBoard -> {
                // Доска одна на все проекты: экран проекта выбирает свой проект, в том числе после восстановления.
                board.onIntent(BoardIntent.SelectProject(config.projectId))
                Child.ProjectBoard(config.projectId)
            }
            Config.Settings -> Child.Settings(settingsFactory(componentContext))
            Config.Board -> Child.Board(boardFactory(componentContext, boardNavigation).also { boardComponent = it })
            is Config.Archive -> Child.Archive(archive, config.selectedProjectId)
            Config.MyWeek -> Child.MyWeek(myWeekFactory(componentContext, ::openCard))
            Config.Inbox -> Child.Inbox(inbox)
            is Config.WeekArchive -> Child.WeekArchive(
                weekArchiveFactory.create(componentContext, config.projectId, config.projectName, config.weekStart, config.cardId, ::closeWeekArchive),
            )
        }

    private data class SearchConfig(val projectId: String?, val projectName: String?)

    private data class QuickAddConfig(val activeProjectId: String?)

    private data class VoiceConfig(
        val activeProjectId: String?,
        val target: VoiceInputTarget = VoiceInputTarget.Command,
        val initialText: String = "",
        val commentCallback: ((String) -> Unit)? = null,
    )

    @Serializable
    private sealed interface Config {
        @Serializable data object ProjectList : Config
        @Serializable data class ProjectBoard(val projectId: String) : Config
        @Serializable data object Settings : Config
        @Serializable data object Board : Config
        @Serializable data class Archive(val selectedProjectId: String? = null) : Config
        @Serializable data object MyWeek : Config
        @Serializable data object Inbox : Config
        @Serializable data class WeekArchive(val projectId: String, val projectName: String, val weekStart: String?, val cardId: String? = null) : Config
    }

    private companion object {
        /** Архив «Входящих» — архив недели без проекта. */
        const val INBOX_PROJECT_ID = ""
    }
}
