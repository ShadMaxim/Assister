package app.assister.week.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.FridayReviewItem
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.MyWeekIntent
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.week.ui.preview.previewFridayReview
import kotlinx.collections.immutable.persistentListOf

@Composable
fun FridayReviewSection(
    review: FridayReviewItem,
    onIntent: (MyWeekIntent) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography

    Column(
        modifier = modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.dialog)
            .border(FridayReviewDimens.hairline, colors.borderDefault, AssisterTheme.shapes.dialog)
            .padding(FridayReviewDimens.spacingXl),
        verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingL),
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingXs)) {
                Text("ПЯТНИЧНЫЙ ОБЗОР", style = type.label, color = colors.textMuted)
                Text("Проверь, что завершить и что перенести в план", style = type.panelTitle, color = colors.textPrimary)
            }
            val cards = review.groups.flatMap { it.cards }
            if (cards.isEmpty()) {
                Text("На этой неделе пока нет карточек для обзора", style = type.body, color = colors.textSecondary)
            } else {
                val done = cards.count { it.isDone }
                val open = cards.count { !it.isDone }
                val repeated = cards.count { !it.isDone && it.carryCount >= 2 }
                Text("Выполнено: $done · Осталось: $open · Перенесено несколько раз: $repeated", style = type.body, color = colors.textSecondary)
            }
        },
    )
}

@Composable
fun FridayReviewActions(card: MyWeekCardItem, onIntent: (MyWeekIntent) -> Unit, compact: Boolean = false) {
    if (card.isDone || card.carryCount < 2) return
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    var splitCard by remember { mutableStateOf<MyWeekCardItem?>(null) }
    var splitTitle by remember(splitCard?.id) { mutableStateOf(splitCard?.let { "Продолжить: ${it.title}" }.orEmpty()) }
    ReviewCard(card, onIntent, compact, onSplit = { splitCard = it }, showHeader = false)

    splitCard?.let { card ->
        Dialog(
            onDismissRequest = { splitCard = null },
            properties = DialogProperties(usePlatformDefaultWidth = !compact),
            content = {
                Column(
                    modifier = (if (compact) Modifier.fillMaxWidth().padding(AssisterSpacing.xl) else Modifier.size(
                        width = FridayReviewDimens.dialogWidth,
                        height = AssisterSizes.Desktop.projectDialogHeight,
                    ))
                        .background(colors.surfaceRaised, AssisterTheme.shapes.dialog)
                        .border(FridayReviewDimens.hairline, colors.borderStrong, AssisterTheme.shapes.dialog)
                        .padding(horizontal = FridayReviewDimens.spacingXxl, vertical = FridayReviewDimens.spacingXl),
                    verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingXl),
                    content = {
                        Text("Разделить задачу", style = type.screenTitle, color = colors.textPrimary)
                        Text(
                            text = "Исходная карточка останется в плане. Новая появится в текущей неделе проекта.",
                            style = type.body,
                            color = colors.textSecondary,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingXs)) {
                            Text("КАРТОЧКА-ПРОДОЛЖЕНИЕ", style = type.label, color = colors.textMuted)
                            AssisterTextField(
                                value = splitTitle,
                                onValueChange = { splitTitle = it },
                                placeholder = "Название карточки",
                                onSubmit = { if (splitTitle.isNotBlank()) { onIntent(MyWeekIntent.SplitReviewCard(card.id, splitTitle)); splitCard = null } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Text(
                            text = "Отмена",
                            modifier = Modifier.align(Alignment.End).clickable(role = Role.Button) { splitCard = null }
                                .padding(FridayReviewDimens.spacingS),
                            style = type.bodyStrong,
                            color = colors.textSecondary,
                        )
                        Text(
                            text = "Создать карточку",
                            modifier = Modifier.align(Alignment.End)
                                .background(if (splitTitle.isNotBlank()) colors.accent else colors.controlOff, AssisterTheme.shapes.control)
                                .semantics { contentDescription = "Создать карточку-продолжение" }
                                .clickable(enabled = splitTitle.isNotBlank(), role = Role.Button) {
                                    onIntent(MyWeekIntent.SplitReviewCard(card.id, splitTitle))
                                    splitCard = null
                                }.padding(horizontal = FridayReviewDimens.spacingL, vertical = FridayReviewDimens.spacingS),
                            style = type.bodyStrong,
                            color = if (splitTitle.isNotBlank()) colors.onAccent else colors.textMuted,
                        )
                    },
                )
            },
        )
    }
}

@Composable
@Preview(name = "Обзор", widthDp = 720)
private fun FridayReviewSection_ContentPreview() {
    AssisterPreview { FridayReviewSection(previewFridayReview, {}) }
}

@Composable
@Preview(name = "Обзор на телефоне", widthDp = 412)
private fun FridayReviewSection_CompactPreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) { FridayReviewSection(previewFridayReview, {}, compact = true) }
}

@Composable
@Preview(name = "Нет карточек", widthDp = 720)
private fun FridayReviewSection_EmptyPreview() {
    AssisterPreview { FridayReviewSection(FridayReviewItem(persistentListOf()), {}) }
}
