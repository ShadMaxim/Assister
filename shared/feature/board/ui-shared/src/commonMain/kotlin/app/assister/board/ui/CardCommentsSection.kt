package app.assister.board.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardIntent
import app.assister.board.api.CardDetailsItem
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.collections.immutable.persistentListOf

private object CardCommentsSectionDimens {
    val spacingS = AssisterSpacing.s
    val spacingXs = AssisterSpacing.xs
}

@Composable
fun CardCommentsSection(card: CardDetailsItem, onIntent: (BoardIntent) -> Unit, returnFocus: () -> Unit,
    autoFocus: Boolean, focusRequest: Int, onVoice: ((String, (String) -> Unit) -> Unit)? = null) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    var draft by rememberSaveable(card.id) { mutableStateOf("") }
    var submittedVersion by rememberSaveable(card.id) { mutableStateOf<Int?>(null) }
    val focus = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(autoFocus, focusRequest) { if (autoFocus || focusRequest > 0) { focus.requestFocus(); bring.bringIntoView() } }
    LaunchedEffect(card.commentVersion, submittedVersion) {
        val previous = submittedVersion
        if (previous != null && card.commentVersion > previous) { draft = ""; submittedVersion = null }
    }
    fun send() {
        if (!card.commentAdding && draft.isNotBlank()) {
            submittedVersion = card.commentVersion
            onIntent(BoardIntent.AddCardComment(card.id, draft.trim()))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(CardCommentsSectionDimens.spacingS)) {
        Text("ЖУРНАЛ", style = typography.meta, color = colors.textMuted)
        card.timeline.forEach { item ->
            androidx.compose.runtime.key(item.id) {
                Column(verticalArrangement = Arrangement.spacedBy(CardCommentsSectionDimens.spacingXs)) {
                    Text("${item.source} · ${item.date}", style = typography.meta, color = colors.textMuted)
                    if (item.isComment) Text(item.text, style = typography.body, color = colors.textPrimary)
                    else Text(item.text, style = typography.caption, color = colors.textMuted)
                }
            }
        }
        AssisterTextField(draft, { if (!card.commentAdding) { draft = it; submittedVersion = null } }, "Комментарий… (C)", ::send,
            Modifier.fillMaxWidth().bringIntoViewRequester(bring).focusRequester(focus).semantics { contentDescription = "Новый комментарий" }.onPreviewKeyEvent { event ->
                if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) { if (!card.commentAdding) returnFocus(); true } else false
            })
        if (onVoice != null) Text("🎙 Диктовать", Modifier.semantics { contentDescription = "Диктовать комментарий" }.clickable(role = Role.Button) {
            onVoice(draft) { text -> if (text.isNotBlank()) draft = listOf(draft.trimEnd(), text.trim()).filter(String::isNotBlank).joinToString("\n") }
        }.padding(CardCommentsSectionDimens.spacingXs), style = typography.caption, color = colors.textPrimary)
        if (card.commentError && submittedVersion != null) Text("Не удалось отправить комментарий. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
        Text("Отправить", Modifier.semantics { contentDescription = "Отправить комментарий" }
            .clickable(enabled = !card.commentAdding, role = Role.Button, onClick = ::send).padding(CardCommentsSectionDimens.spacingXs),
            style = typography.caption, color = colors.textPrimary)
    }
}

@Composable
@Preview(name = "Журнал и комментарии", widthDp = 355)
private fun CardCommentsSection_TimelinePreview() {
    AssisterPreview {
        CardCommentsSection(previewCardDetails, {}, {}, autoFocus = false, focusRequest = 0)
    }
}

@Composable
@Preview(name = "Пустой журнал", widthDp = 355)
private fun CardCommentsSection_EmptyPreview() {
    AssisterPreview {
        CardCommentsSection(previewCardDetails.copy(timeline = persistentListOf()), {}, {}, autoFocus = false, focusRequest = 0)
    }
}

@Composable
@Preview(name = "Ошибка отправки", widthDp = 355)
private fun CardCommentsSection_ErrorPreview() {
    AssisterPreview {
        CardCommentsSection(previewCardDetails.copy(commentError = true), {}, {}, autoFocus = false, focusRequest = 0)
    }
}

@Composable
@Preview(name = "Отправка", widthDp = 355)
private fun CardCommentsSection_AddingPreview() {
    AssisterPreview { CardCommentsSection(previewCardDetails.copy(commentAdding = true), {}, {}, autoFocus = false, focusRequest = 0) }
}

@Composable
@Preview(name = "С диктовкой", widthDp = 355)
private fun CardCommentsSection_VoicePreview() {
    AssisterPreview { CardCommentsSection(previewCardDetails, {}, {}, autoFocus = false, focusRequest = 0, onVoice = { _, _ -> }) }
}
