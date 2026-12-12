package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxUiState
import app.assister.inbox.ui.preview.previewInbox

private object InboxQuickFieldDimens {
    val commandBar = AssisterSizes.Desktop.commandBar
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingL = AssisterSpacing.l
    val spacingS = AssisterSpacing.s
    val spacingM = AssisterSpacing.m
    val spacingColumnInset = AssisterSpacing.columnInset
}

@Composable
internal fun InboxQuickField(state: InboxUiState, onIntent: (InboxIntent) -> Unit, modifier: Modifier) {
    val colors = AssisterTheme.colors
    val shapes = AssisterTheme.shapes
    val typography = AssisterTheme.typography
    AssisterTextField(
        value = state.draft,
        onValueChange = { onIntent(InboxIntent.EditDraft(it)) },
        placeholder = "Записать во входящие — без проекта и колонки",
        onSubmit = { onIntent(InboxIntent.Submit) },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "Новая задача во входящие" },
        readOnly = state.adding,
        decoration = { field ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = InboxQuickFieldDimens.commandBar)
                    .background(colors.surfaceRaised, shapes.panel)
                    .border(InboxQuickFieldDimens.hairlineStroke, colors.borderStrong, shapes.panel)
                    .padding(start = InboxQuickFieldDimens.spacingL, end = InboxQuickFieldDimens.spacingS),
                horizontalArrangement = Arrangement.spacedBy(InboxQuickFieldDimens.spacingM),
                verticalAlignment = Alignment.CenterVertically,
                content = {
                    Text("+", Modifier.clearAndSetSemantics {}, style = typography.screenTitle, color = colors.textMuted)
                    Column(Modifier.weight(1f)) { field() }
                    if (state.adding) {
                        Text("Сохранение…", style = typography.meta, color = colors.textMuted)
                    } else {
                        Text(
                            text = "↵",
                            modifier = Modifier.clearAndSetSemantics {}
                                .border(InboxQuickFieldDimens.hairlineStroke, colors.borderStrong, shapes.tag)
                                .padding(horizontal = InboxQuickFieldDimens.spacingColumnInset, vertical = InboxQuickFieldDimens.hairlineStroke),
                            style = typography.label,
                            color = colors.textMuted,
                        )
                    }
                },
            )
        },
    )
}

@Composable
@Preview(name = "Пустое поле", widthDp = 575)
private fun InboxQuickField_EmptyPreview() {
    AssisterPreview {
        InboxQuickField(previewInbox, {}, Modifier.fillMaxWidth())
    }
}

@Composable
@Preview(name = "Черновик", widthDp = 575)
private fun InboxQuickField_DraftPreview() {
    AssisterPreview {
        InboxQuickField(previewInbox.copy(draft = "Проверить сборку"), {}, Modifier.fillMaxWidth())
    }
}

@Composable
@Preview(name = "Ошибка добавления", widthDp = 575)
private fun InboxQuickField_ErrorPreview() {
    AssisterPreview {
        InboxQuickField(previewInbox.copy(draft = "Проверить сборку", addFailed = true), {}, Modifier.fillMaxWidth())
    }
}

@Composable
@Preview(name = "Добавление", widthDp = 575)
private fun InboxQuickField_AddingPreview() {
    AssisterPreview { InboxQuickField(previewInbox.copy(draft = "Проверить сборку", adding = true), {}, Modifier.fillMaxWidth()) }
}
