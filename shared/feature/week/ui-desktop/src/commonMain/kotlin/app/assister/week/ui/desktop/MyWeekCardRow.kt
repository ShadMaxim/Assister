package app.assister.week.ui.desktop

import app.assister.week.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.components.AssisterCardMeta
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.cardMetaParts
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.MyWeekIntent
import app.assister.week.ui.preview.previewWeekCard

private object MyWeekCardRowDimens {
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingS = AssisterSpacing.s
    val progressStroke = AssisterSizes.Stroke.progress
}

@Composable
internal fun MyWeekCardRow(card: MyWeekCardItem, selected: Boolean, onIntent: (MyWeekIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.card
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(if (selected) colors.surfaceSelected else colors.surfaceRaised, shape)
            .border(MyWeekCardRowDimens.hairlineStroke, if (selected) colors.accent else colors.borderDefault, shape)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button) { onIntent(MyWeekIntent.OpenCard(card.id)) }
            .padding(MyWeekCardRowDimens.spacingS),
        horizontalArrangement = Arrangement.spacedBy(MyWeekCardRowDimens.spacingS),
        verticalAlignment = Alignment.Top,
        content = {
            AssisterCheckbox(
                checked = card.isDone,
                onCheckedChange = { onIntent(MyWeekIntent.SetCardDone(card.id, it)) },
                modifier = Modifier.padding(top = MyWeekCardRowDimens.progressStroke),
                enabled = !card.statusSaving,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = card.title,
                    style = AssisterTheme.typography.listTitle,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    color = if (card.isDone) colors.textDone else colors.textPrimary,
                    textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None,
                )
                AssisterCardMeta(
                    parts = cardMetaParts(
                        deadline = card.deadline,
                        isOverdue = card.isOverdue,
                        isDone = card.isDone,
                        checklistDone = card.checklistDone,
                        checklistTotal = card.checklistTotal,
                        commentCount = card.commentCount,
                        carryCount = card.carryCount,
                    ),
                    isDone = card.isDone,
                )
                if (card.statusError) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
            }
            if (selected) Text(
                text = "↵ открыть в проекте",
                modifier = Modifier.semantics { contentDescription = "Открыть в проекте" },
                style = AssisterTheme.typography.meta,
                color = colors.textMuted,
            )
        },
    )
}

@Composable
@Preview(name = "Выбранная", widthDp = 640)
private fun MyWeekCardRow_SelectedPreview() {
    AssisterPreview {
        MyWeekCardRow(previewWeekCard, selected = true, onIntent = {})
    }
}

@Composable
@Preview(name = "Выполненная", widthDp = 640)
private fun MyWeekCardRow_DonePreview() {
    AssisterPreview {
        MyWeekCardRow(previewWeekCard.copy(isDone = true), selected = false, onIntent = {})
    }
}

@Composable
@Preview(name = "Просроченная", widthDp = 640)
private fun MyWeekCardRow_OverduePreview() {
    AssisterPreview {
        MyWeekCardRow(previewWeekCard.copy(isOverdue = true), selected = false, onIntent = {})
    }
}

@Composable
@Preview(name = "Обычная, переносилась", widthDp = 640)
private fun MyWeekCardRow_CarriedPreview() {
    AssisterPreview { MyWeekCardRow(previewWeekCard.copy(carryCount = 2), selected = false, onIntent = {}) }
}

@Composable
@Preview(name = "Сохранение статуса", widthDp = 640)
private fun MyWeekCardRow_SavingPreview() {
    AssisterPreview { MyWeekCardRow(previewWeekCard.copy(statusSaving = true), selected = false, onIntent = {}) }
}

@Composable
@Preview(name = "Ошибка статуса", widthDp = 640)
private fun MyWeekCardRow_ErrorPreview() {
    AssisterPreview { MyWeekCardRow(previewWeekCard.copy(statusError = true), selected = false, onIntent = {}) }
}
