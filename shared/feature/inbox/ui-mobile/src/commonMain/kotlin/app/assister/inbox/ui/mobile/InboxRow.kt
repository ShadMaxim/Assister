package app.assister.inbox.ui.mobile

import app.assister.inbox.ui.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextDecoration
import app.assister.core.ui.theme.AssisterRadius
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.inbox.ui.preview.previewInboxCard

@Composable
internal fun InboxRow(card: InboxCardItem, selected: Boolean, enabled: Boolean, onIntent: (InboxIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.projectRow)
            .background(if (selected) colors.surfaceSelected else colors.bgBase).semantics { this.selected = selected },
        verticalAlignment = Alignment.CenterVertically,
        content = {
        Box(
            modifier = Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Выполнено: ${card.title}" }
                .toggleable(card.isDone, enabled = enabled && !card.statusSaving, role = Role.Checkbox) { if (it) haptic.performHapticFeedback(HapticFeedbackType.Confirm); onIntent(InboxIntent.SetDone(card.id, it)) },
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
            modifier = Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget).clickable(enabled = enabled, role = Role.Button) { onIntent(InboxIntent.OpenTriage(card.id)) }
                .padding(vertical = AssisterSpacing.s, horizontal = AssisterSpacing.xs),
            verticalArrangement = Arrangement.Center,
            content = {
            Text(
                text = card.title,
                style = AssisterTheme.typography.body,
                color = if (card.isDone) colors.textDone else colors.textPrimary,
                textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None,
            )
            Text(card.metadata, style = AssisterTheme.typography.meta, color = colors.textSecondary)
            if (card.statusFailed) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
        },
        )
        Text(
            text = "разобрать ›",
            modifier = Modifier.clickable(enabled = enabled, role = Role.Button) { onIntent(InboxIntent.OpenTriage(card.id)) }
                .padding(AssisterSpacing.s),
            style = AssisterTheme.typography.meta,
            color = colors.textSecondary,
        )
    },
    )
}

@Composable
private fun InboxRowPreview(card: InboxCardItem = previewInboxCard, selected: Boolean = false, enabled: Boolean = true) {
    AssisterMobilePreview { InboxRow(card, selected, enabled) {} }
}

@Composable
@Preview(name = "Открытая", widthDp = 412)
private fun InboxRow_OpenPreview() = InboxRowPreview()

@Composable
@Preview(name = "Выбранная", widthDp = 412)
private fun InboxRow_SelectedPreview() = InboxRowPreview(selected = true)

@Composable
@Preview(name = "Выполненная", widthDp = 412)
private fun InboxRow_DonePreview() = InboxRowPreview(previewInboxCard.copy(isDone = true))

@Composable
@Preview(name = "Недоступна", widthDp = 412)
private fun InboxRow_DisabledPreview() = InboxRowPreview(enabled = false)

@Composable
@Preview(name = "Сохранение статуса", widthDp = 412)
private fun InboxRow_SavingPreview() = InboxRowPreview(previewInboxCard.copy(statusSaving = true))

@Composable
@Preview(name = "Ошибка статуса", widthDp = 412)
private fun InboxRow_FailedPreview() = InboxRowPreview(previewInboxCard.copy(statusFailed = true))
