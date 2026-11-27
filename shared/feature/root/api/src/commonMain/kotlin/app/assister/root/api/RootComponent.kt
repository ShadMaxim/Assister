package app.assister.root.api

import app.assister.board.api.BoardComponent
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value

/**
 * Корень навигации приложения. Новые разделы («Моя неделя», «Входящие», «Архив», «Настройки»)
 * добавляются сюда отдельными дочерними компонентами.
 */
interface RootComponent {
    val stack: Value<ChildStack<*, Child>>

    sealed interface Child {
        class Board(val component: BoardComponent) : Child
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext): RootComponent
    }
}
