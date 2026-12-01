package app.assister.root.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.root.api.SearchComponent
import app.assister.root.api.SearchIntent

@Composable
internal fun SearchDialog(component: SearchComponent, onDismiss: () -> Unit, onEditCommand: (String) -> Unit) {
    val state by component.uiState.collectAsState()
    Dialog(
        onDismissRequest = {
            if (!state.saving) {
                if (state.deadlineEditor != null) component.onIntent(SearchIntent.CancelDeadline) else onDismiss()
            }
        },
        properties = DialogProperties(dismissOnBackPress = !state.saving, usePlatformDefaultWidth = false),
    ) {
        SearchScreen(state, { intent ->
            if (intent == SearchIntent.EditTextCommand && state.textCommand != null) onEditCommand(state.query)
            else component.onIntent(intent)
        }, onDismiss)
    }
}
