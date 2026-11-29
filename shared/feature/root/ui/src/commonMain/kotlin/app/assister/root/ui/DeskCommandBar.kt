package app.assister.root.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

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
        modifier.height(AssisterSizes.Desktop.commandBar)
            .background(colors.surfaceRaised, AssisterTheme.shapes.panel)
            .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.panel)
            .padding(start = AssisterSpacing.l, end = AssisterSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m),
    ) {
        Row(Modifier.weight(1f).height(AssisterSizes.Desktop.commandBar)
            .semantics { contentDescription = if (onSearch == null) "Поиск и команды недоступны" else "Поиск и команды" }
            .clickable(enabled = onSearch != null, role = Role.Button) { onSearch?.invoke() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
            val iconColor = colors.textMuted
            Canvas(Modifier.size(AssisterSpacing.xl)) {
                val stroke = AssisterSizes.Stroke.progress.toPx()
                drawLine(iconColor, Offset(size.width * .2f, size.height * .3f), Offset(size.width * .45f, size.height * .5f), stroke, StrokeCap.Round)
                drawLine(iconColor, Offset(size.width * .45f, size.height * .5f), Offset(size.width * .2f, size.height * .7f), stroke, StrokeCap.Round)
                drawLine(iconColor, Offset(size.width * .56f, size.height * .74f), Offset(size.width * .85f, size.height * .74f), stroke, StrokeCap.Round)
            }
            Text(placeholder, Modifier.weight(1f), style = AssisterTheme.typography.body, color = colors.textMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (onSearch == null) Text("скоро", style = AssisterTheme.typography.meta, color = colors.textMuted, maxLines = 1)
            Text("⌘K", Modifier.border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.item)
                .padding(horizontal = AssisterSpacing.xs), style = AssisterTheme.typography.meta, color = colors.textMuted, maxLines = 1)
        }
        Row(Modifier.height(AssisterSizes.Desktop.statusBar)
            .background(if (onVoice != null) colors.accent else colors.controlOff, AssisterTheme.shapes.card)
            .semantics { contentDescription = if (onVoice == null) "Голосовая команда недоступна" else "Голосовая команда" }
            .clickable(enabled = onVoice != null, role = Role.Button) { onVoice?.invoke() }
            .padding(horizontal = AssisterSpacing.m),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
            val iconColor = if (onVoice != null) colors.onAccent else colors.textMuted
            Canvas(Modifier.size(AssisterSizes.Desktop.checkbox)) {
                val stroke = AssisterSizes.Stroke.progress.toPx()
                drawRoundRect(iconColor, topLeft = Offset(size.width * .35f, size.height * .1f), size = Size(size.width * .3f, size.height * .5f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * .15f), style = Stroke(stroke))
                drawArc(iconColor, 0f, 180f, false, Offset(size.width * .16f, size.height * .31f), Size(size.width * .68f, size.height * .5f), style = Stroke(stroke, cap = StrokeCap.Round))
                drawLine(iconColor, Offset(size.width * .5f, size.height * .81f), Offset(size.width * .5f, size.height * .98f), stroke, StrokeCap.Round)
            }
            Text("⌥Space", style = AssisterTheme.typography.meta, color = iconColor, maxLines = 1)
        }
    }
}
