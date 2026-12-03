package app.assister.week.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.FridayReviewGroupItem
import app.assister.week.api.FridayReviewItem
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.MyWeekIntent

private object FridayReviewDimens {
    val dialogWidth = AssisterSizes.Desktop.projectDialogWidth
    val projectDot = AssisterSizes.Desktop.projectDot
    val buttonHeight = AssisterSizes.Desktop.projectButtonHeight
    val hairline = AssisterSizes.Stroke.hairline
    val spacingXs = AssisterSpacing.xs
    val spacingS = AssisterSpacing.s
    val spacingM = AssisterSpacing.m
    val spacingL = AssisterSpacing.l
    val spacingXl = AssisterSpacing.xl
    val spacingXxl = AssisterSpacing.xxl
}

@Composable
internal fun FridayReviewSection(
    review: FridayReviewItem,
    onIntent: (MyWeekIntent) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    var splitCard by remember { mutableStateOf<MyWeekCardItem?>(null) }
    var splitTitle by remember(splitCard?.id) { mutableStateOf(splitCard?.let { "Продолжить: ${it.title}" }.orEmpty()) }

    Column(
        modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.dialog)
            .border(FridayReviewDimens.hairline, colors.borderDefault, AssisterTheme.shapes.dialog)
            .padding(FridayReviewDimens.spacingXl),
        verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingL),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingXs)) {
            Text("ПЯТНИЧНЫЙ ОБЗОР", style = type.label, color = colors.textMuted)
            Text("Проверь, что завершить и что перенести в план", style = type.panelTitle, color = colors.textPrimary)
        }
        val groups = review.groups.filter { it.cards.isNotEmpty() }
        if (groups.isEmpty()) {
            Text("На этой неделе пока нет карточек для обзора", style = type.body, color = colors.textSecondary)
        } else {
            groups.forEach { group -> ReviewProject(group, onIntent, compact) { card ->
                splitCard = card
                splitTitle = "Продолжить: ${card.title}"
            } }
        }
    }

    splitCard?.let { card ->
        Dialog(
            onDismissRequest = { splitCard = null },
            properties = DialogProperties(usePlatformDefaultWidth = !compact),
        ) {
            Column(
                (if (compact) Modifier.fillMaxWidth().padding(AssisterSpacing.xl) else Modifier.size(
                    width = FridayReviewDimens.dialogWidth,
                    height = AssisterSizes.Desktop.projectDialogHeight,
                ))
                    .background(colors.surfaceRaised, AssisterTheme.shapes.dialog)
                    .border(FridayReviewDimens.hairline, colors.borderStrong, AssisterTheme.shapes.dialog)
                    .padding(horizontal = FridayReviewDimens.spacingXxl, vertical = FridayReviewDimens.spacingXl),
                verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingXl),
            ) {
                Text("Разделить задачу", style = type.screenTitle, color = colors.textPrimary)
                Text("Исходная карточка останется в плане. Новая появится в текущей неделе проекта.",
                    style = type.body, color = colors.textSecondary)
                Column(verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingXs)) {
                    Text("КАРТОЧКА-ПРОДОЛЖЕНИЕ", style = type.label, color = colors.textMuted)
                    AssisterTextField(
                        splitTitle,
                        { splitTitle = it },
                        "Название карточки",
                        { if (splitTitle.isNotBlank()) { onIntent(MyWeekIntent.SplitReviewCard(card.id, splitTitle)); splitCard = null } },
                        Modifier.fillMaxWidth(),
                    )
                }
                Text("Отмена", Modifier.align(Alignment.End).clickable(role = Role.Button) { splitCard = null }
                    .padding(FridayReviewDimens.spacingS), style = type.bodyStrong, color = colors.textSecondary)
                Text("Создать карточку", Modifier.align(Alignment.End)
                    .background(if (splitTitle.isNotBlank()) colors.accent else colors.controlOff, AssisterTheme.shapes.control)
                    .semantics { contentDescription = "Создать карточку-продолжение" }
                    .clickable(enabled = splitTitle.isNotBlank(), role = Role.Button) {
                        onIntent(MyWeekIntent.SplitReviewCard(card.id, splitTitle))
                        splitCard = null
                    }.padding(horizontal = FridayReviewDimens.spacingL, vertical = FridayReviewDimens.spacingS),
                    style = type.bodyStrong, color = if (splitTitle.isNotBlank()) colors.onAccent else colors.textMuted)
            }
        }
    }
}

@Composable
private fun ReviewProject(group: FridayReviewGroupItem, onIntent: (MyWeekIntent) -> Unit, compact: Boolean, onSplit: (MyWeekCardItem) -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) {
            Box(Modifier.size(FridayReviewDimens.projectDot).background(projectColor(group.color), CircleShape))
            Text(group.name, style = type.bodyStrong, color = colors.textPrimary)
        }
        val done = group.cards.filter { it.isDone }
        val transitioning = group.cards.filterNot { it.isDone }
        if (done.isNotEmpty()) {
            Text("ГОТОВЫ К АРХИВУ · ${done.size}", style = type.meta, color = colors.textMuted)
            done.forEach { ReviewCard(it, onIntent, compact, onSplit) }
        }
        if (transitioning.isNotEmpty()) {
            Text("ПЕРЕХОДЯТ · ${transitioning.size}", style = type.meta, color = colors.textMuted)
            transitioning.forEach { ReviewCard(it, onIntent, compact, onSplit) }
        }
        HorizontalDivider(thickness = FridayReviewDimens.hairline, color = colors.borderDefault)
    }
}

@Composable
private fun ReviewCard(card: MyWeekCardItem, onIntent: (MyWeekIntent) -> Unit, compact: Boolean, onSplit: (MyWeekCardItem) -> Unit) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(
        Modifier.fillMaxWidth().background(colors.bgBase, AssisterTheme.shapes.control)
            .padding(FridayReviewDimens.spacingM),
        verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) {
            Text(if (card.isDone) "✓" else "○", style = type.bodyStrong, color = if (card.isDone) colors.accentText else colors.textMuted)
            Text(card.title, Modifier.weight(1f).then(if (card.isDone) Modifier else Modifier.clickable(role = Role.Button) {
                onIntent(MyWeekIntent.OpenCard(card.id))
            }),
                style = type.body, color = colors.textPrimary)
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
                    if (card.reviewKeptInPlan) "Оставлено" else "Оставить в плане",
                    enabled = enabled,
                    compact = compact,
                    modifier = actionModifier,
                ) { onIntent(MyWeekIntent.KeepReviewCard(card.id)) }
            }
            if (compact) Column(verticalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) { actions(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(FridayReviewDimens.spacingS)) { actions(Modifier.weight(1f)) }
            if (card.reviewBusy) Text("Сохраняю…", style = type.caption, color = colors.textMuted)
        }
    }
}

@Composable
private fun ReviewAction(label: String, enabled: Boolean, compact: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    Text(
        label,
        modifier.height(if (compact) AssisterSizes.Android.touchTarget else FridayReviewDimens.buttonHeight)
            .background(if (enabled) colors.surfaceRaised else colors.controlOff, AssisterTheme.shapes.control)
            .border(FridayReviewDimens.hairline, colors.borderDefault, AssisterTheme.shapes.control)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = FridayReviewDimens.spacingS, vertical = FridayReviewDimens.spacingXs),
        style = AssisterTheme.typography.caption,
        color = if (enabled) colors.textPrimary else colors.textMuted,
        maxLines = 1,
    )
}

private fun carryPlural(count: Int): String = when {
    count % 100 in 11..14 -> "раз"
    count % 10 == 1 -> "раз"
    count % 10 in 2..4 -> "раза"
    else -> "раз"
}
