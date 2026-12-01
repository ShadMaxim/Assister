package app.assister.root.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.quickadd.api.QuickAddComponent
import app.assister.quickadd.ui.QuickAddScreen

@Composable
internal fun QuickAddDialog(component: QuickAddComponent, onDismiss: () -> Unit) {
    val state by component.uiState.collectAsState()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        QuickAddScreen(state, component::onIntent)
    }
}
