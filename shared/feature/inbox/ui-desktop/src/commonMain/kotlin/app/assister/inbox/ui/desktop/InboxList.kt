package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxCardItem
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState
import app.assister.inbox.ui.preview.previewInbox

private object InboxListDimens {
    val spacingXxl = AssisterSpacing.xxl
    val spacingL = AssisterSpacing.l
    val spacingXl = AssisterSpacing.xl
    val spacingToast = AssisterSpacing.toast
    val spacingXxs = AssisterSpacing.xxs
}

@Composable
internal fun InboxList(
    state: InboxUiState,
    onIntent: (InboxIntent) -> Unit,
    quickFieldModifier: Modifier,
    modifier: Modifier,
) {
    val typography = AssisterTheme.typography
    val colors = AssisterTheme.colors
    val listState = rememberLazyListState()
    val selectedIndex = state.cards.indexOfFirst { it.id == state.selectedCardId }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == selectedIndex }) {
            listState.scrollToItem(selectedIndex)
        }
    }
    Column(
        modifier = modifier.padding(horizontal = InboxListDimens.spacingXxl).padding(top = InboxListDimens.spacingL, bottom = InboxListDimens.spacingXl),
        verticalArrangement = Arrangement.spacedBy(InboxListDimens.spacingXl),
        content = {
            InboxQuickField(state, onIntent, quickFieldModifier)
            if (state.addFailed) {
                Text("Не удалось записать задачу. Нажмите Enter, чтобы повторить.", style = typography.body, color = colors.danger)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(InboxListDimens.spacingToast),
                verticalArrangement = Arrangement.spacedBy(InboxListDimens.spacingXxs),
                itemVerticalAlignment = Alignment.CenterVertically,
                content = {
                    Text("Входящие", style = typography.screenTitle, color = colors.textPrimary)
                    state.openCount?.let { openCount ->
                        val archive = if (state.doneCount > 0) {
                            " · в архив входящих при закрытии недели"
                        } else {
                            ""
                        }
                        Text("$openCount открыто · ${state.doneCount} выполнено$archive", style = typography.meta, color = colors.textMuted)
                    }
                },
            )
            if (state.loading) AssisterStateMessage("Загрузка входящих…")
            if (state.loadFailed) AssisterStateMessage("Не удалось загрузить входящие", onRetry = { onIntent(InboxIntent.Retry) })
            if (state.openCount == 0 && state.doneCount == 0 && !state.loadFailed) {
                AssisterStateMessage("Во входящих пока нет задач")
            }
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(InboxListDimens.spacingXxs)) {
                items(state.cards, key = InboxCardItem::id) { card ->
                    InboxCardRow(
                        card = card,
                        isSelected = card.id == state.selectedCardId,
                        canOpen = state.triage?.saving != true,
                        onOpen = { onIntent(InboxIntent.OpenTriage(card.id)) },
                        onCheckedChange = { done -> onIntent(InboxIntent.SetDone(card.id, done)) },
                    )
                }
            }
        },
    )
}

@Composable
@Preview(name = "Список карточек", widthDp = 620, heightDp = 400)
private fun InboxList_CardsPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxList(previewInbox, {}, Modifier, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Список пуст", widthDp = 620, heightDp = 400)
private fun InboxList_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        InboxList(InboxUiState(loading = false, openCount = 0), {}, Modifier, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Загрузка", widthDp = 620, heightDp = 400)
private fun InboxList_LoadingPreview() {
    AssisterPreview(padding = 0.dp) { InboxList(InboxUiState(), {}, Modifier, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Ошибка загрузки", widthDp = 620, heightDp = 400)
private fun InboxList_ErrorPreview() {
    AssisterPreview(padding = 0.dp) { InboxList(InboxUiState(loading = false, loadFailed = true), {}, Modifier, Modifier.fillMaxSize()) }
}
