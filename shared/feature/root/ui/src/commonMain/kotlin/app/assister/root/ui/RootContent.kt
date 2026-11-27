package app.assister.root.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.board.ui.BoardContent
import app.assister.root.api.RootComponent
import com.arkivanov.decompose.extensions.compose.stack.Children

@Composable
fun RootContent(component: RootComponent, modifier: Modifier = Modifier) {
    Children(stack = component.stack, modifier = modifier) { child ->
        when (val instance = child.instance) {
            is RootComponent.Child.Board -> BoardContent(instance.component, Modifier.fillMaxSize())
        }
    }
}
