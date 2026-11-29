package app.assister.root.impl

import app.assister.board.api.BoardComponent
import app.assister.board.api.ArchiveComponent
import app.assister.root.api.RootComponent
import app.assister.root.api.RootComponent.Child
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pushNew
import com.arkivanov.decompose.router.stack.pop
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
    @Assisted componentContext: ComponentContext,
) : RootComponent,
    ComponentContext by componentContext {

    private val navigation = StackNavigation<Config>()

    // Конфигурации не сериализуются: на desktop состояние навигации не восстанавливается после перезапуска.
    override val stack: Value<ChildStack<*, Child>> = childStack(
        source = navigation,
        serializer = null,
        initialConfiguration = Config.Board,
        handleBackButton = true,
        childFactory = ::child,
    )

    override fun showArchive() { navigation.pushNew(Config.Archive) }

    override fun showBoard() { navigation.pop() }

    private fun child(config: Config, componentContext: ComponentContext): Child =
        when (config) {
            Config.Board -> Child.Board(boardComponentFactory(componentContext))
            Config.Archive -> Child.Archive(archiveComponentFactory(componentContext))
        }

    private sealed interface Config {
        data object Board : Config
        data object Archive : Config
    }
}
