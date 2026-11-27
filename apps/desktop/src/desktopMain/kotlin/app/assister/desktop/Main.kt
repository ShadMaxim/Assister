package app.assister.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.assister.core.ui.theme.AssisterPlatform
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.RootContent
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.extensions.compose.lifecycle.LifecycleController
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import dev.zacsweers.metro.createGraph
import javax.swing.SwingUtilities

fun main() {
    val graph = createGraph<DesktopAppGraph>()
    val lifecycle = LifecycleRegistry()
    val root = runOnUiThread {
        graph.rootComponentFactory(DefaultComponentContext(lifecycle = lifecycle))
    }

    application {
        val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
        LifecycleController(lifecycleRegistry = lifecycle, windowState = windowState)
        Window(onCloseRequest = ::exitApplication, state = windowState, title = "Assister") {
            AssisterTheme(platform = AssisterPlatform.Desktop) {
                RootContent(component = root, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/** Компоненты Decompose создаются на главном потоке Swing. */
private fun <T> runOnUiThread(block: () -> T): T {
    if (SwingUtilities.isEventDispatchThread()) return block()
    var result: Result<T>? = null
    SwingUtilities.invokeAndWait { result = runCatching(block) }
    return requireNotNull(result).getOrThrow()
}
