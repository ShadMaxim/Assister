package app.assister.quickadd.ui.mobile

import app.assister.quickadd.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.quickadd.api.*

@Composable
fun QuickAddDialog(component: QuickAddComponent) {
    val state by component.uiState.collectAsState()
    Dialog(
        onDismissRequest = { component.onIntent(QuickAddIntent.Dismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = !state.submitting && state.result?.busy != true, dismissOnClickOutside = false),
        content = {
        QuickAddSheet(state, component::onIntent)
    },
    )
}
