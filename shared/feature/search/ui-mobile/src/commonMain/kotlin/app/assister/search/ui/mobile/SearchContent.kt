package app.assister.search.ui.mobile

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import app.assister.search.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Modifier
import app.assister.search.api.*

@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun SearchContent(component: SearchComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    // Системное «назад» работает как Esc: закрывает редактор дедлайна, затем поиск.
    BackHandler { component.onIntent(SearchIntent.Dismiss) }
    val haptic = LocalHapticFeedback.current
    SearchScreen(
        state = state,
        onIntent = { intent ->
            if (intent is SearchIntent.RunCommand && intent.command == SearchCommand.ToggleDone &&
                state.items.any { it.id == intent.id && !it.isDone }) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            }
            component.onIntent(intent)
        },
        onDismiss = { component.onIntent(SearchIntent.Dismiss) },
        modifier = modifier,
    )
}
