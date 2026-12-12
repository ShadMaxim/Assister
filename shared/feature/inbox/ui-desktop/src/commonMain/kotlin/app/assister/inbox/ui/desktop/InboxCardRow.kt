package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxCardItem
import app.assister.inbox.ui.preview.previewInboxCard

private object InboxCardRowDimens {
    val inboxRow = AssisterSizes.Desktop.inboxRow
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingM = AssisterSpacing.m
    val spacingS = AssisterSpacing.s
    val spacingXxs = AssisterSpacing.xxs
}

@Composable
internal fun InboxCardRow(
    card: InboxCardItem,
    isSelected: Boolean,
    canOpen: Boolean,
    onOpen: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shape = AssisterTheme.shapes.card
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = InboxCardRowDimens.inboxRow)
            .background(if (isSelected) colors.surfaceSelected else colors.surfaceRaised, shape)
            .border(InboxCardRowDimens.hairlineStroke, if (isSelected) colors.accent else colors.borderDefault, shape)
            .semantics { selected = isSelected }
            .clickable(enabled = canOpen, onClickLabel = "Разобрать задачу", onClick = onOpen)
            .padding(horizontal = InboxCardRowDimens.spacingM, vertical = InboxCardRowDimens.spacingS),
        horizontalArrangement = Arrangement.spacedBy(InboxCardRowDimens.spacingM),
        verticalAlignment = Alignment.CenterVertically,
        content = {
            AssisterCheckbox(
                checked = card.isDone,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.semantics { contentDescription = card.title },
                enabled = !card.statusSaving && (canOpen || !isSelected),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(InboxCardRowDimens.spacingXxs)) {
                Text(
                    text = card.title,
                    style = typography.body,
                    color = if (card.isDone) colors.textDone else colors.textPrimary,
                    textDecoration = if (card.isDone) TextDecoration.LineThrough else null,
                )
                Text(card.metadata, style = typography.meta, color = colors.textMuted)
                if (card.statusFailed) {
                    Text("Не удалось изменить статус", style = typography.caption, color = colors.danger)
                }
            }
            if (isSelected) Text("M — разобрать", style = typography.meta, color = colors.accent)
        },
    )
}

@Composable
@Preview(name = "Выбранная карточка", widthDp = 620)
private fun InboxCardRow_SelectedPreview() {
    AssisterPreview {
        InboxCardRow(previewInboxCard, isSelected = true, canOpen = true, onOpen = {}, onCheckedChange = {})
    }
}

@Composable
@Preview(name = "Выполненная карточка", widthDp = 620)
private fun InboxCardRow_DonePreview() {
    AssisterPreview {
        InboxCardRow(previewInboxCard.copy(isDone = true), isSelected = false, canOpen = true, onOpen = {}, onCheckedChange = {})
    }
}

@Composable
@Preview(name = "Ошибка статуса", widthDp = 620)
private fun InboxCardRow_ErrorPreview() {
    AssisterPreview {
        InboxCardRow(previewInboxCard.copy(statusFailed = true), isSelected = false, canOpen = true, onOpen = {}, onCheckedChange = {})
    }
}

@Composable
@Preview(name = "Обычная", widthDp = 620)
private fun InboxCardRow_DefaultPreview() {
    AssisterPreview { InboxCardRow(previewInboxCard, isSelected = false, canOpen = true, onOpen = {}, onCheckedChange = {}) }
}

@Composable
@Preview(name = "Сохранение статуса", widthDp = 620)
private fun InboxCardRow_SavingPreview() {
    AssisterPreview { InboxCardRow(previewInboxCard.copy(statusSaving = true), isSelected = false, canOpen = true, onOpen = {}, onCheckedChange = {}) }
}

@Composable
@Preview(name = "Нельзя открыть", widthDp = 620)
private fun InboxCardRow_LockedPreview() {
    AssisterPreview { InboxCardRow(previewInboxCard, isSelected = false, canOpen = false, onOpen = {}, onCheckedChange = {}) }
}
