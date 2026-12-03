package app.assister.root.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object DeskCommandBarDimens {
    val commandBar = AssisterSizes.Desktop.commandBar
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingL = AssisterSpacing.l
    val spacingS = AssisterSpacing.s
    val spacingM = AssisterSpacing.m
    val spacingXl = AssisterSpacing.xl
    val progressStroke = AssisterSizes.Stroke.progress
    val spacingXs = AssisterSpacing.xs
    val statusBar = AssisterSizes.Desktop.statusBar
    val checkbox = AssisterSizes.Desktop.checkbox
}

/** Общая точка входа для будущих поиска и голоса; null обозначает недоступное действие. */
@Composable
internal fun DeskCommandBar(
    placeholder: String,
    onSearch: (() -> Unit)?,
    onVoice: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = AssisterTheme.colors
    Row(
        modifier.height(DeskCommandBarDimens.commandBar)
            .background(colors.surfaceRaised, AssisterTheme.shapes.panel)
            .border(DeskCommandBarDimens.hairlineStroke, colors.borderStrong, AssisterTheme.shapes.panel)
            .padding(start = DeskCommandBarDimens.spacingL, end = DeskCommandBarDimens.spacingS),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DeskCommandBarDimens.spacingM),
    ) {
        Row(Modifier.weight(1f).height(DeskCommandBarDimens.commandBar)
            .semantics { contentDescription = if (onSearch == null) "Поиск и команды недоступны" else "Поиск и команды" }
            .clickable(enabled = onSearch != null, role = Role.Button) { onSearch?.invoke() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DeskCommandBarDimens.spacingM)) {
            val iconColor = colors.textMuted
            Canvas(Modifier.size(DeskCommandBarDimens.spacingXl)) {
                val stroke = DeskCommandBarDimens.progressStroke.toPx()
                drawLine(iconColor, Offset(size.width * .2f, size.height * .3f), Offset(size.width * .45f, size.height * .5f), stroke, StrokeCap.Round)
                drawLine(iconColor, Offset(size.width * .45f, size.height * .5f), Offset(size.width * .2f, size.height * .7f), stroke, StrokeCap.Round)
                drawLine(iconColor, Offset(size.width * .56f, size.height * .74f), Offset(size.width * .85f, size.height * .74f), stroke, StrokeCap.Round)
            }
            Text(placeholder, Modifier.weight(1f), style = AssisterTheme.typography.body, color = colors.textMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (onSearch == null) Text("скоро", style = AssisterTheme.typography.meta, color = colors.textMuted, maxLines = 1)
            Text(if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) "Ctrl+K" else "⌘K", Modifier.border(DeskCommandBarDimens.hairlineStroke, colors.borderStrong, AssisterTheme.shapes.item)
                .padding(horizontal = DeskCommandBarDimens.spacingXs), style = AssisterTheme.typography.meta, color = colors.textMuted, maxLines = 1)
        }
        Row(Modifier.height(DeskCommandBarDimens.statusBar)
            .background(if (onVoice != null) colors.accent else colors.controlOff, AssisterTheme.shapes.card)
            .semantics { contentDescription = if (onVoice == null) "Голосовая команда недоступна" else "Голосовая команда" }
            .clickable(enabled = onVoice != null, role = Role.Button) { onVoice?.invoke() }
            .padding(horizontal = DeskCommandBarDimens.spacingM),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DeskCommandBarDimens.spacingXs)) {
            val iconColor = if (onVoice != null) colors.onAccent else colors.textMuted
            Canvas(Modifier.size(DeskCommandBarDimens.checkbox)) {
                val stroke = DeskCommandBarDimens.progressStroke.toPx()
                drawRoundRect(iconColor, topLeft = Offset(size.width * .35f, size.height * .1f), size = Size(size.width * .3f, size.height * .5f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * .15f), style = Stroke(stroke))
                drawArc(iconColor, 0f, 180f, false, Offset(size.width * .16f, size.height * .31f), Size(size.width * .68f, size.height * .5f), style = Stroke(stroke, cap = StrokeCap.Round))
                drawLine(iconColor, Offset(size.width * .5f, size.height * .81f), Offset(size.width * .5f, size.height * .98f), stroke, StrokeCap.Round)
            }
            Text(if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) "Alt+Space" else "⌥Space", style = AssisterTheme.typography.meta, color = iconColor, maxLines = 1)
        }
    }
}

@Composable
@Preview(name = "Строка команд", widthDp = 700)
private fun DeskCommandBar_EnabledPreview() {
    AssisterPreview {
        DeskCommandBar("Найти проекты и карточки", onSearch = {}, onVoice = {})
    }
}

@Composable
@Preview(name = "Недоступные действия", widthDp = 420)
private fun DeskCommandBar_UnavailablePreview() {
    AssisterPreview {
        DeskCommandBar("Найти или скомандовать…", onSearch = null, onVoice = null)
    }
}
