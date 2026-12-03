package app.assister.root.impl

import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.domain.api.model.SearchTarget
import app.assister.inbox.api.InboxIntent
import app.assister.quickadd.api.QuickAddComponent
import app.assister.root.api.SearchComponent
import app.assister.root.api.WeekArchiveComponent
import app.assister.root.impl.search.SearchComponentFactory
import app.assister.root.impl.voice.VoiceComponentFactory
import app.assister.root.api.VoiceComponent
import app.assister.root.api.VoiceInputTarget
import app.assister.quickadd.api.QuickAddIntent
import app.assister.board.api.ArchiveComponent
import app.assister.inbox.api.InboxComponent
import app.assister.root.api.RootComponent
import app.assister.root.api.RootComponent.Child
import kotlinx.serialization.Serializable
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
import com.arkivanov.decompose.router.stack.pushNew
import com.arkivanov.decompose.router.stack.navigate
import com.arkivanov.decompose.value.Value
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultRootComponentFactory : RootComponent.Factory {
    override fun invoke(componentContext: ComponentContext): DefaultRootComponent
}

@AssistedInject
class DefaultRootComponent(
    private val settingsFactory: app.assister.root.api.SettingsComponent.Factory,
    private val boardComponentFactory: BoardComponent.Factory,
    private val archiveComponentFactory: ArchiveComponent.Factory,
    private val weekArchiveFactory: WeekArchiveComponent.Factory,
    private val myWeekFactory: app.assister.week.api.MyWeekComponent.Factory,
    inboxFactory: InboxComponent.Factory,
    searchFactory: SearchComponentFactory,
    quickAddFactory: QuickAddComponent.Factory,
    voiceFactory: VoiceComponentFactory,
    @Assisted componentContext: ComponentContext,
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
        childFactory = { _, context -> searchFactory.create(context, ::openSearchResult) },
    )

    override val quickAdd: Value<ChildSlot<*, QuickAddComponent>> = childSlot(
        source = quickAddNavigation,
        serializer = null,
        key = "quickAdd",
        handleBackButton = true,
        childFactory = { config, context -> quickAddFactory.create(context, config.activeProjectId, ::dismissQuickAdd) },
    )

    override val voice: Value<ChildSlot<*, VoiceComponent>> = childSlot(
        source = voiceNavigation, serializer = null, key = "voice", handleBackButton = true,
        childFactory = { config, context -> voiceFactory.create(context, config.activeProjectId, config.target, config.initialText, ::dismissVoice) { text ->
            dismissVoice()
            if (config.target == VoiceInputTarget.Command) {
                showQuickAdd(config.activeProjectId)
                if (text.isNotEmpty()) quickAdd.value.child?.instance?.onIntent(QuickAddIntent.EditText(text))
            } else config.commentCallback?.invoke(text)
        } },
    )

    override fun showVoice(activeProjectId: String?) = voiceNavigation.activate(VoiceConfig(activeProjectId))
    override fun showCommentVoice(initialText: String, onText: (String) -> Unit) = voiceNavigation.activate(VoiceConfig(null, VoiceInputTarget.Comment, initialText, onText))
    override fun dismissVoice() = voiceNavigation.dismiss()

    override fun showQuickAdd(activeProjectId: String?) = quickAddNavigation.activate(QuickAddConfig(activeProjectId))

    override fun dismissQuickAdd() = quickAddNavigation.dismiss()

    override fun showSearch() = searchNavigation.activate(SearchConfig)

    override fun dismissSearch() = searchNavigation.dismiss()

    // Состояние «Входящих» нужно боковой панели на любом экране.
    override val inbox = inboxFactory(childContext(key = "inbox"))
    override val archive by lazy { archiveComponentFactory(childContext(key = "archive")) }

    // Сохраняем стек при пересоздании Activity.
    override val stack: Value<ChildStack<*, Child>> = childStack(
        source = navigation,
        serializer = Config.serializer(),
        initialConfiguration = Config.Board,
        handleBackButton = true,
        childFactory = ::child,
    )

    override fun showProjects() { navigation.navigate { listOf(Config.Board, Config.Projects) } }

    override fun showAndroidProject(projectId: String) {
        (stack.value.items.first().instance as Child.Board).component.onIntent(BoardIntent.SelectProject(projectId))
        navigation.navigate { listOf(Config.Board, Config.Projects, Config.AndroidBoard(projectId)) }
    }

    override fun showSettings() { navigation.navigate { if (it.lastOrNull() == Config.Projects) listOf(Config.Board, Config.Projects, Config.Settings) else listOf(Config.Board, Config.Settings) } }

    override fun showArchive() { navigation.pushNew(Config.Archive()) }

    override fun showBoard() { navigation.navigate { listOf(Config.Board) } }

    override fun showMyWeek() { navigation.navigate { listOf(Config.Board, Config.MyWeek) } }

    override fun openAndroidWeekCard(projectId: String, cardId: String) {
        navigation.navigate { listOf(Config.Board, Config.MyWeek, Config.AndroidBoard(projectId)) }
        (stack.value.items.first().instance as Child.Board).component.onIntent(BoardIntent.OpenProjectCard(projectId, cardId))
    }

    override fun showInbox() { navigation.navigate { listOf(Config.Board, Config.Inbox) } }

    override fun showInboxArchive() { navigation.navigate { listOf(Config.Board, Config.Inbox, Config.WeekArchive("", "Входящие", null)) } }

    /** Открывает исходную карточку «Моей недели» на доске её проекта. */
    private fun openCard(projectId: String, cardId: String) {
        showBoard()
        val board = stack.value.items.first().instance as Child.Board
        board.component.onIntent(BoardIntent.OpenProjectCard(projectId, cardId))
    }

    override fun showWeekArchive(projectId: String, projectName: String, weekStart: String?) {
        navigation.pushNew(Config.WeekArchive(projectId, projectName, weekStart))
    }

    private fun openSearchResult(target: SearchTarget) {
        when (target) {
            is SearchTarget.Board -> {
                val projectId = target.projectId.value
                val cardId = target.cardId
                if (stack.value.active.instance is Child.AndroidBoard || stack.value.active.instance is Child.Projects) {
                    showAndroidProject(projectId)
                    if (cardId != null) (stack.value.items.first().instance as Child.Board).component.onIntent(BoardIntent.OpenProjectCard(projectId, cardId.value))
                } else if (cardId != null) {
                    openCard(projectId, cardId.value)
                } else {
                    showBoard()
                    val board = stack.value.active.instance as Child.Board
                    board.component.onIntent(BoardIntent.SelectProject(projectId))
                }
            }
            is SearchTarget.WeekArchive -> navigation.navigate {
                listOf(Config.Board, Config.WeekArchive(
                    target.projectId.value, target.projectName, target.weekStart.toString(), target.cardId.value,
                ))
            }
            is SearchTarget.Inbox -> {
                showInbox()
                inbox.onIntent(InboxIntent.SelectCard(target.cardId.value))
            }
            is SearchTarget.InboxArchive -> navigation.navigate {
                listOf(Config.Board, Config.Inbox, Config.WeekArchive("", "Входящие", target.weekStart.toString(), target.cardId.value))
            }
            is SearchTarget.ArchivedProjects -> navigation.navigate {
                listOf(Config.Board, Config.Archive(target.projectId.value))
            }
        }
        dismissSearch()
    }

    private fun child(config: Config, componentContext: ComponentContext): Child =
        when (config) {
            Config.Projects -> Child.Projects
            is Config.AndroidBoard -> Child.AndroidBoard(config.projectId)
            Config.Settings -> Child.Settings(settingsFactory(componentContext))
            Config.Board -> Child.Board(boardComponentFactory(componentContext))
            is Config.Archive -> Child.Archive(archive, config.selectedProjectId)
            Config.MyWeek -> Child.MyWeek(myWeekFactory(componentContext, ::openCard))
            Config.Inbox -> Child.Inbox(inbox)
            is Config.WeekArchive -> Child.WeekArchive(weekArchiveFactory.create(componentContext, config.projectId, config.projectName, config.weekStart, config.cardId))
        }

    private data object SearchConfig

    private data class QuickAddConfig(val activeProjectId: String?)

    private data class VoiceConfig(
        val activeProjectId: String?,
        val target: VoiceInputTarget = VoiceInputTarget.Command,
        val initialText: String = "",
        val commentCallback: ((String) -> Unit)? = null,
    )

    @Serializable
    private sealed interface Config {
        @Serializable data object Projects : Config
        @Serializable data class AndroidBoard(val projectId: String) : Config
        @Serializable data object Settings : Config
        @Serializable data object Board : Config
        @Serializable data class Archive(val selectedProjectId: String? = null) : Config
        @Serializable data object MyWeek : Config
        @Serializable data object Inbox : Config
        @Serializable data class WeekArchive(val projectId: String, val projectName: String, val weekStart: String?, val cardId: String? = null) : Config
    }
}
