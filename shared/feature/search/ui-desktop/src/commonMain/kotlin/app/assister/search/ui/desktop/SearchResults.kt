package app.assister.search.ui.desktop

import app.assister.search.ui.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.search.api.SearchIntent
import app.assister.search.api.SearchUiState
import app.assister.search.ui.preview.previewSearch
import app.assister.search.ui.preview.previewSearchItem
import kotlinx.collections.immutable.persistentListOf

private object SearchResultsDimens {
    val spacingXxs = AssisterSpacing.xxs
}

@Composable
internal fun SearchResults(state: SearchUiState, onIntent: (SearchIntent) -> Unit, modifier: Modifier) {
    val listState = key(state.query, state.includeArchive) { rememberLazyListState() }
    val label = remember(state.items) {
        when {
            state.items.all { it.isProject } -> "ПРОЕКТЫ"
            state.items.none { it.isProject } -> "КАРТОЧКИ"
            else -> "РЕЗУЛЬТАТЫ"
        }
    }
    LazyColumn(state = listState, modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SearchResultsDimens.spacingXxs)) {
        item { SearchSectionTitle("$label · ${state.items.size}") }
        items(state.items, key = { it.id }) { item ->
            SearchResultRow(item, item.id == state.selectedId, enabled = !state.saving && state.deadlineEditor == null) {
                onIntent(SearchIntent.OpenItem(item.id))
            }
        }
    }
    LaunchedEffect(listState, state.selectedId) {
        val index = state.items.indexOfFirst { it.id == state.selectedId }
        if (index < 0) return@LaunchedEffect
        val listIndex = index + 1
        val layout = listState.layoutInfo
        if (layout.visibleItemsInfo.isNotEmpty() && layout.visibleItemsInfo.none {
                it.index == listIndex && it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset
            }) {
            listState.scrollToItem(listIndex)
        }
    }
}

@Composable
@Preview(name = "Результаты поиска", widthDp = 700, heightDp = 200)
private fun SearchResults_CardsPreview() {
    AssisterPreview {
        SearchResults(previewSearch, {}, Modifier.fillMaxWidth())
    }
}

@Composable
@Preview(name = "Проекты и карточки", widthDp = 700, heightDp = 200)
private fun SearchResults_MixedPreview() {
    AssisterPreview {
        SearchResults(
            state = previewSearch.copy(items = persistentListOf(previewSearchItem, previewSearchItem.copy(
                id = "project", title = "Релизы", titleMatches = persistentListOf(0..4), metadata = "Проект", isProject = true,
            ))),
            onIntent = {},
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
@Preview(name = "Нет результатов", widthDp = 700, heightDp = 200)
private fun SearchResults_EmptyPreview() {
    AssisterPreview { SearchResults(previewSearch.copy(items = persistentListOf(), selectedId = null), {}, Modifier.fillMaxWidth()) }
}

@Composable
@Preview(name = "Команды заблокированы", widthDp = 700, heightDp = 200)
private fun SearchResults_SavingPreview() {
    AssisterPreview { SearchResults(previewSearch.copy(saving = true), {}, Modifier.fillMaxWidth()) }
}
