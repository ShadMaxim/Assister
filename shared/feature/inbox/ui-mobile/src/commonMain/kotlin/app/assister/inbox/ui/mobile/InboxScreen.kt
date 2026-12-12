package app.assister.inbox.ui.mobile

import app.assister.inbox.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.UndoNoticeItem
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.inbox.ui.preview.previewInbox
import app.assister.inbox.ui.preview.previewInboxTriage
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun InboxScreen(state: InboxUiState, onIntent: (InboxIntent) -> Unit, onArchive: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    LaunchedEffect(state.selectedCardId, state.cards.map { it.id }, state.triage?.cardId, state.loading, state.loadFailed) {
        val visibleCards = state.cards.filterNot { it.id == state.triage?.cardId }
        val cardIndex = visibleCards.indexOfFirst { it.id == state.selectedCardId }
        if (cardIndex >= 0) {
            val prefix = 1 + (if (state.loading) 1 else 0) + (if (state.loadFailed) 1 else 0) + (if (state.triage != null) 1 else 0)
            listState.scrollToItem(prefix + cardIndex)
        }
    }
    Box(modifier.fillMaxSize().imePadding().background(colors.bgBase)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    Text("Входящие", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
                    state.openCount?.let { Text("$it открыто · без проекта и колонки", style = AssisterTheme.typography.meta, color = colors.textSecondary) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                        AssisterTextField(
                            value = state.draft,
                            onValueChange = { onIntent(InboxIntent.EditDraft(it)) },
                            placeholder = "Записать во входящие",
                            onSubmit = { onIntent(InboxIntent.Submit) },
                            modifier = Modifier.weight(1f).semantics { contentDescription = "Новая задача во входящие" },
                            readOnly = state.adding,
                        )
                        Box(
                            modifier = Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Добавить задачу во входящие" }
                                .clickable(enabled = !state.adding && state.draft.isNotBlank(), role = Role.Button) { onIntent(InboxIntent.Submit) },
                            contentAlignment = Alignment.Center,
                            content = {
                            Text("+", style = AssisterTheme.typography.screenTitle, color = colors.accent)
                        },
                        )
                    }
                    if (state.adding) Text("Сохранение…", style = AssisterTheme.typography.caption, color = colors.textSecondary)
                    if (state.addFailed) Text("Не удалось записать задачу. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
                    Text(
                        text = "Архив входящих",
                        modifier = Modifier.heightIn(min = AssisterSizes.Android.touchTarget).clickable(role = Role.Button, onClick = onArchive)
                            .wrapContentHeight(Alignment.CenterVertically),
                        style = AssisterTheme.typography.caption,
                        color = colors.textSecondary,
                    )
                }
            }
            if (state.loading) item(key = "loading") { AssisterStateMessage("Загрузка входящих…", Modifier.padding(AssisterSpacing.xl)) }
            if (state.loadFailed) item(key = "error") { AssisterStateMessage("Не удалось загрузить входящие", Modifier.padding(AssisterSpacing.xl)) { onIntent(InboxIntent.Retry) } }
            state.triage?.let { triage -> item(key = "triage:${triage.cardId}") { InboxTriage(triage, onIntent, { focus.clearFocus() }) } }
            if (!state.loading && !state.loadFailed && state.cards.isEmpty()) item(key = "empty") {
                AssisterStateMessage("Во входящих пока нет задач", Modifier.padding(AssisterSpacing.xl))
            }
            items(state.cards.filterNot { it.id == state.triage?.cardId }, key = { "card:${it.id}" }) { card ->
                InboxRow(card, selected = card.id == state.selectedCardId, enabled = state.triage?.saving != true, onIntent = onIntent)
            }
            item(key = "bottom") { Spacer(Modifier.height(AssisterSpacing.xxl)) }
        }
        state.undoNotice?.let { notice ->
            AssisterUndoNotice(notice.message, { onIntent(InboxIntent.UndoMove(notice.id)) }, Modifier.align(Alignment.BottomCenter).padding(AssisterSpacing.xl), notice.destination, notice.busy, notice.error)
        }
    }
}

@Composable
private fun InboxScreenPreview(state: InboxUiState) {
    AssisterMobilePreview { InboxScreen(state, {}, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Список", widthDp = 412, heightDp = 915)
private fun InboxScreen_ContentPreview() = InboxScreenPreview(previewInbox)

@Composable
@Preview(name = "Загрузка", widthDp = 412, heightDp = 915)
private fun InboxScreen_LoadingPreview() = InboxScreenPreview(InboxUiState())

@Composable
@Preview(name = "Ошибка загрузки", widthDp = 412, heightDp = 915)
private fun InboxScreen_ErrorPreview() = InboxScreenPreview(InboxUiState(loading = false, loadFailed = true))

@Composable
@Preview(name = "Пусто", widthDp = 412, heightDp = 915)
private fun InboxScreen_EmptyPreview() = InboxScreenPreview(InboxUiState(loading = false, openCount = 0))

@Composable
@Preview(name = "Добавление", widthDp = 412, heightDp = 915)
private fun InboxScreen_AddingPreview() = InboxScreenPreview(previewInbox.copy(draft = "Купить молоко", adding = true))

@Composable
@Preview(name = "Ошибка добавления", widthDp = 412, heightDp = 915)
private fun InboxScreen_AddFailedPreview() = InboxScreenPreview(previewInbox.copy(draft = "Купить молоко", addFailed = true))

@Composable
@Preview(name = "Разбор", widthDp = 412, heightDp = 915)
private fun InboxScreen_TriagePreview() = InboxScreenPreview(previewInbox.copy(triage = previewInboxTriage))

@Composable
@Preview(name = "Отмена переноса", widthDp = 412, heightDp = 915)
private fun InboxScreen_UndoPreview() = InboxScreenPreview(previewInbox.copy(cards = persistentListOf(), undoNotice = UndoNoticeItem(1, "Задача перенесена", "Android · Текущая неделя")))
