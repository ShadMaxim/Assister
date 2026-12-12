package app.assister.week.ui

import androidx.compose.foundation.background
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
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.MyWeekIntent
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.week.ui.preview.previewCarriedWeekCard
import app.assister.week.ui.preview.previewWeekCard

@Composable
internal fun ReviewCard(card: MyWeekCardItem, onIntent: (MyWeekIntent) -> Unit, compact: Boolean, showHeader: Boolean = true, onSplit: (MyWeekCardItem) -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(
        modifier = Modifier.fillMaxWidth().background(colors.bgBase, AssisterTheme.shapes.control)
            .padding(FridayReviewDimens.spacingM),
        verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS),
        content = {
            if (showHeader) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) {
                Text(if (card.isDone) "✓" else "○", style = type.bodyStrong, color = if (card.isDone) colors.accentText else colors.textMuted)
                Text(
                    text = card.title,
                    modifier = Modifier.weight(1f).then(if (card.isDone) Modifier else Modifier.clickable(role = Role.Button) {
                        onIntent(MyWeekIntent.OpenCard(card.id))
                    }),
                    style = type.body,
                    color = colors.textPrimary,
                )
                if (!card.isDone && card.carryCount > 0) {
                    Text("↻${card.carryCount}", style = type.meta, color = colors.warning)
                }
            }
            if (!card.isDone && card.carryCount >= 2) {
                Text("Переносили ${card.carryCount} ${carryPlural(card.carryCount)} — стоит пересмотреть план.", style = type.caption, color = colors.warning)
                if (card.reviewError) Text("Не удалось изменить план. Попробуй ещё раз.", style = type.caption, color = colors.danger)
                val enabled = !card.reviewBusy && !card.reviewKeptInPlan
                val actions: @Composable (Modifier) -> Unit = { actionModifier ->
                    ReviewAction("Разделить", enabled = enabled, compact = compact, modifier = actionModifier) { onSplit(card) }
                    ReviewAction("Отложить", enabled = enabled, compact = compact, modifier = actionModifier) {
                        onIntent(MyWeekIntent.DeferReviewCard(card.id))
                    }
                    ReviewAction(
                        label = if (card.reviewKeptInPlan) "Оставлено" else "Оставить в плане",
                        enabled = enabled,
                        compact = compact,
                        modifier = actionModifier,
                        onClick = { onIntent(MyWeekIntent.KeepReviewCard(card.id)) },
                    )
                }
                if (compact) Column(verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) { actions(Modifier.fillMaxWidth()) }
                else Row(horizontalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) { actions(Modifier.weight(1f)) }
                if (card.reviewBusy) Text("Сохраняю…", style = type.caption, color = colors.textMuted)
            }
        },
    )
}

private fun carryPlural(count: Int): String = when {
    count % 100 in 11..14 -> "раз"
    count % 10 == 1 -> "раз"
    count % 10 in 2..4 -> "раза"
    else -> "раз"
}

@Composable
private fun ReviewCardPreview(card: MyWeekCardItem, compact: Boolean = false) {
    if (compact) AssisterMobilePreview(padding = AssisterSpacing.m) { ReviewCard(card, {}, true) {} }
    else AssisterPreview { ReviewCard(card, {}, false) {} }
}

@Composable
@Preview(name = "Выполненная", widthDp = 720)
private fun ReviewCard_DonePreview() = ReviewCardPreview(previewWeekCard.copy(isDone = true))

@Composable
@Preview(name = "Перенесена один раз", widthDp = 720)
private fun ReviewCard_CarriedOncePreview() = ReviewCardPreview(previewWeekCard.copy(carryCount = 1))

@Composable
@Preview(name = "Тянется", widthDp = 720)
private fun ReviewCard_StalePreview() = ReviewCardPreview(previewCarriedWeekCard)

@Composable
@Preview(name = "Тянется на телефоне", widthDp = 412)
private fun ReviewCard_StaleCompactPreview() = ReviewCardPreview(previewCarriedWeekCard, compact = true)

@Composable
@Preview(name = "Сохранение", widthDp = 720)
private fun ReviewCard_BusyPreview() = ReviewCardPreview(previewCarriedWeekCard.copy(reviewBusy = true))

@Composable
@Preview(name = "Оставлено в плане", widthDp = 720)
private fun ReviewCard_KeptPreview() = ReviewCardPreview(previewCarriedWeekCard.copy(reviewKeptInPlan = true))

@Composable
@Preview(name = "Ошибка", widthDp = 720)
private fun ReviewCard_ErrorPreview() = ReviewCardPreview(previewCarriedWeekCard.copy(reviewError = true))
