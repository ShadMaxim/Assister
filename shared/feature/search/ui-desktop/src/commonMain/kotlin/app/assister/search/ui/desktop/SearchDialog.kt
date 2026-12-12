package app.assister.search.ui.desktop

import app.assister.search.ui.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.search.api.SearchComponent
import app.assister.search.api.SearchIntent

@Composable
fun SearchDialog(component: SearchComponent) {
    val state by component.uiState.collectAsState()
    Dialog(
        onDismissRequest = { component.onIntent(SearchIntent.Dismiss) },
        properties = DialogProperties(dismissOnBackPress = !state.saving, usePlatformDefaultWidth = false),
        content = {
            SearchScreen(state, component::onIntent) { component.onIntent(SearchIntent.Dismiss) }
        },
    )
}
