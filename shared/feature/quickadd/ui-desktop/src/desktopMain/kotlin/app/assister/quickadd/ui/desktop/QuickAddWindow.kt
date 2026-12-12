package app.assister.quickadd.ui.desktop

import app.assister.quickadd.ui.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.QuickAddComponent
import app.assister.quickadd.ui.QuickAddScreen

/** Отдельное лёгкое окно macOS для глобального быстрого ввода. */
@Composable
fun QuickAddWindow(component: QuickAddComponent, focusRequest: Int, onDismiss: () -> Unit, onClosed: () -> Unit) {
    val state by component.uiState.collectAsState()
    val windowState = rememberWindowState(
        width = AssisterSizes.Desktop.quickAddWidth,
        height = AssisterSizes.Desktop.quickAddHeight,
        position = WindowPosition(Alignment.Center),
    )
    Window(
        onCloseRequest = onDismiss,
        state = windowState,
        title = "Быстро добавить",
        resizable = false,
        undecorated = true,
        transparent = true,
        alwaysOnTop = true,
        content = {
            DisposableEffect(component) { onDispose(onClosed) }
            AssisterTheme(formFactor = AssisterFormFactor.Desktop) {
                QuickAddScreen(state, component::onIntent)
            }
            LaunchedEffect(focusRequest) {
                window.toFront()
                window.requestFocus()
            }
        },
    )
}
