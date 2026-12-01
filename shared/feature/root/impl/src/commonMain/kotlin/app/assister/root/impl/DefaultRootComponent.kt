package app.assister.root.impl

import app.assister.board.api.BoardComponent
import app.assister.board.api.ArchiveComponent
import app.assister.inbox.api.InboxComponent
import app.assister.root.api.RootComponent
import app.assister.root.api.RootComponent.Child
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.childContext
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
    private val boardComponentFactory: BoardComponent.Factory,
    private val archiveComponentFactory: ArchiveComponent.Factory,
    private val weekArchiveFactory: app.assister.root.api.WeekArchiveComponent.Factory,
    private val myWeekFactory: app.assister.week.api.MyWeekComponent.Factory,
    inboxFactory: InboxComponent.Factory,
    @Assisted componentContext: ComponentContext,
) : RootComponent,
    ComponentContext by componentContext {

    private val navigation = StackNavigation<Config>()

    // Состояние «Входящих» нужно боковой панели на любом экране.
    override val inbox = inboxFactory(childContext(key = "inbox"))

    // Конфигурации не сериализуются: на desktop состояние навигации не восстанавливается после перезапуска.
    override val stack: Value<ChildStack<*, Child>> = childStack(
        source = navigation,
        serializer = null,
        initialConfiguration = Config.Board,
        handleBackButton = true,
        childFactory = ::child,
    )

    override fun showArchive() { navigation.pushNew(Config.Archive) }

    override fun showBoard() { navigation.navigate { listOf(Config.Board) } }

    override fun showMyWeek() { navigation.navigate { listOf(Config.Board, Config.MyWeek) } }

    override fun showInbox() { navigation.navigate { listOf(Config.Board, Config.Inbox) } }

    override fun showInboxArchive() { navigation.navigate { listOf(Config.Board, Config.Inbox, Config.WeekArchive("", "Входящие", null)) } }

    /** Открывает исходную карточку «Моей недели» на доске её проекта. */
    private fun openCard(projectId: String, cardId: String) {
        showBoard()
        val board = stack.value.items.first().instance as Child.Board
        board.component.onIntent(app.assister.board.api.BoardIntent.OpenProjectCard(projectId, cardId))
    }

    override fun showWeekArchive(projectId: String, projectName: String, weekStart: String?) {
        navigation.pushNew(Config.WeekArchive(projectId, projectName, weekStart))
    }

    private fun child(config: Config, componentContext: ComponentContext): Child =
        when (config) {
            Config.Board -> Child.Board(boardComponentFactory(componentContext))
            Config.Archive -> Child.Archive(archiveComponentFactory(componentContext))
            Config.MyWeek -> Child.MyWeek(myWeekFactory(componentContext, ::openCard))
            Config.Inbox -> Child.Inbox(inbox)
            is Config.WeekArchive -> Child.WeekArchive(weekArchiveFactory.create(componentContext, config.projectId, config.projectName, config.weekStart))
        }

    private sealed interface Config {
        data object Board : Config
        data object Archive : Config
        data object MyWeek : Config
        data object Inbox : Config
        data class WeekArchive(val projectId: String, val projectName: String, val weekStart: String?) : Config
    }
}
