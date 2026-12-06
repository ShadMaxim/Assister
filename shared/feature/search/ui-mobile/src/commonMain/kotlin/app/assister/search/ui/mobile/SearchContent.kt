package app.assister.search.ui.mobile

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import app.assister.search.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.search.api.*

@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun SearchContent(component: SearchComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    // Системное «назад» работает как Esc: закрывает редактор дедлайна, затем поиск.
    BackHandler { component.onIntent(SearchIntent.Dismiss) }
    SearchScreen(state, component::onIntent, { component.onIntent(SearchIntent.Dismiss) }, modifier)
}
