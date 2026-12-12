package app.assister.board.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import app.assister.board.api.CardDetailsItem
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

/** Хронология действий и комментариев карточки. */
@Composable
fun CardTimelineSection(
    card: CardDetailsItem,
    commentContent: @Composable (() -> Unit)? = null,
) {
    var expanded by rememberSaveable(card.id) { mutableStateOf(false) }
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .semantics { stateDescription = if (expanded) "Развернут" else "Свернут" }
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(vertical = AssisterSpacing.s),
            content = {
                Text(
                    text = "ЖУРНАЛ · ${card.timeline.size}",
                    modifier = Modifier.weight(1f),
                    style = typography.meta,
                    color = colors.textSecondary,
                )
                Text(
                    text = if (expanded) "скрыть" else "показать",
                    style = typography.meta,
                    color = colors.textSecondary,
                )
            },
        )
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    if (card.timeline.isEmpty()) Text(
                        text = "Пока нет записей",
                        style = typography.caption,
                        color = colors.textMuted,
                    )
                    Column {
                        card.timeline.forEachIndexed { index, item ->
                            key(item.id) {
                                val marker = AssisterSpacing.xs
                                val stroke = AssisterSpacing.xxs
                                val inset = AssisterSpacing.s
                                Column(
                                    modifier = Modifier.fillMaxWidth().drawBehind {
                                        val x = inset.toPx()
                                        val y = inset.toPx()
                                        if (index > 0) drawLine(
                                            color = colors.borderDefault,
                                            start = Offset(x, 0f),
                                            end = Offset(x, y),
                                            strokeWidth = stroke.toPx(),
                                        )
                                        if (index < card.timeline.lastIndex) drawLine(
                                            color = colors.borderDefault,
                                            start = Offset(x, y),
                                            end = Offset(x, size.height),
                                            strokeWidth = stroke.toPx(),
                                        )
                                        drawCircle(
                                            color = colors.textMuted,
                                            radius = marker.toPx(),
                                            center = Offset(x, y),
                                        )
                                    }.padding(start = AssisterSpacing.xl, bottom = AssisterSpacing.m),
                                    verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs),
                                    content = {
                                        Text(
                                            text = "${item.source} · ${item.date}",
                                            style = typography.meta,
                                            color = colors.textMuted,
                                        )
                                        Text(
                                            text = item.text,
                                            style = if (item.isComment) typography.body else typography.caption,
                                            color = if (item.isComment) colors.textPrimary else colors.textMuted,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    if (commentContent != null) {
                        var adding by rememberSaveable(card.id) { mutableStateOf(false) }
                        if (adding) commentContent() else Text(
                            text = "Добавить комментарий",
                            modifier = Modifier.clickable(role = Role.Button) { adding = true }
                                .padding(vertical = AssisterSpacing.s),
                            style = typography.caption,
                            color = colors.textPrimary,
                        )
                    }
                }
            },
        )
    }
}
