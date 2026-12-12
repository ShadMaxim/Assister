package app.assister.week.ui.mobile

import app.assister.week.ui.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.components.AssisterCardMeta
import app.assister.core.ui.components.cardMetaParts
import app.assister.core.ui.theme.AssisterRadius
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.week.ui.preview.previewWeekCard

@Composable
internal fun MyWeekCard(card: MyWeekCardItem, onIntent: (MyWeekIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val haptic = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.listRow), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Выполнено: ${card.title}" }
                .toggleable(card.isDone, enabled = !card.statusSaving, role = Role.Checkbox) { if (it) haptic.performHapticFeedback(HapticFeedbackType.Confirm); onIntent(MyWeekIntent.SetCardDone(card.id, it)) },
            contentAlignment = Alignment.Center,
            content = {
            val corner = AssisterRadius.tag
            val stroke = AssisterSizes.Stroke.control
            Canvas(Modifier.size(AssisterSizes.Android.checkbox)) {
                val radius = CornerRadius(corner.toPx())
                if (card.isDone) {
                    drawRoundRect(colors.accent, cornerRadius = radius)
                    val check = Path().apply { moveTo(size.width * .24f, size.height * .52f); lineTo(size.width * .43f, size.height * .71f); lineTo(size.width * .77f, size.height * .31f) }
                    drawPath(check, colors.onAccent, style = Stroke(size.width * .14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else {
                    val width = stroke.toPx()
                    drawRoundRect(colors.controlBorder, Offset(width / 2, width / 2), Size(size.width - width, size.height - width), cornerRadius = radius, style = Stroke(width))
                }
            }
        },
        )
        Column(
            modifier = Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget).clickable(role = Role.Button) { onIntent(MyWeekIntent.OpenCard(card.id)) }
                .padding(vertical = AssisterSpacing.s, horizontal = AssisterSpacing.xs),
            verticalArrangement = Arrangement.Center,
            content = {
            Text(
                text = card.title,
                style = AssisterTheme.typography.body,
                color = if (card.isDone) colors.textDone else colors.textPrimary,
                textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            AssisterCardMeta(cardMetaParts(card.deadline, card.isOverdue, card.isDone, card.checklistDone, card.checklistTotal, card.commentCount, card.carryCount), card.isDone)
            if (card.statusError) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
        },
        )
    }
}

@Composable
private fun MyWeekCardPreview(card: MyWeekCardItem) {
    AssisterMobilePreview { MyWeekCard(card) {} }
}

@Composable
@Preview(name = "Открытая", widthDp = 412)
private fun MyWeekCard_OpenPreview() = MyWeekCardPreview(previewWeekCard)

@Composable
@Preview(name = "Просроченная, переносилась", widthDp = 412)
private fun MyWeekCard_OverduePreview() = MyWeekCardPreview(previewWeekCard.copy(isOverdue = true, carryCount = 2))

@Composable
@Preview(name = "Выполненная", widthDp = 412)
private fun MyWeekCard_DonePreview() = MyWeekCardPreview(previewWeekCard.copy(isDone = true))

@Composable
@Preview(name = "Сохранение статуса", widthDp = 412)
private fun MyWeekCard_SavingPreview() = MyWeekCardPreview(previewWeekCard.copy(statusSaving = true))

@Composable
@Preview(name = "Ошибка статуса", widthDp = 412)
private fun MyWeekCard_ErrorPreview() = MyWeekCardPreview(previewWeekCard.copy(statusError = true))
