package app.assister.week.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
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
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.cardMetaParts
import app.assister.core.ui.theme.AssisterRadius
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.*

/** Телефонная версия использует тот же Store и отправляет открытие карточки в Android-навигацию. */
@Composable
fun AndroidMyWeekContent(component: MyWeekComponent, onOpenCard: (String, String) -> Unit, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    AndroidMyWeekScreen(state, { intent ->
        if (intent is MyWeekIntent.OpenCard && intent.cardId != null) {
            val content = state as? MyWeekUiState.Content
            val card = content?.groups?.firstNotNullOfOrNull { group -> group.cards.firstOrNull { it.id == intent.cardId } }
                ?: content?.fridayReview?.groups?.firstNotNullOfOrNull { group -> group.cards.firstOrNull { it.id == intent.cardId } }
            if (card != null) onOpenCard(card.projectId, card.id)
        } else component.onIntent(intent)
    }, modifier)
}

@Composable
internal fun AndroidMyWeekScreen(state: MyWeekUiState, onIntent: (MyWeekIntent) -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val screen = modifier.background(colors.bgBase)
    when (state) {
        MyWeekUiState.Loading -> AssisterStateMessage("Загрузка недели…", screen)
        MyWeekUiState.Error -> AssisterStateMessage("Не удалось загрузить неделю", screen, onRetry = { onIntent(MyWeekIntent.Retry) })
        is MyWeekUiState.Content -> LazyColumn(screen.fillMaxSize()) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    Text("Моя неделя", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
                    Text(state.header, style = AssisterTheme.typography.meta, color = colors.textSecondary)
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
                        val labels = listOf("открыто", "готово", "тянутся")
                        val stats = labels.mapIndexed { index, label -> MyWeekStat(state.summary.stats.getOrNull(index)?.value ?: "0", label) } + MyWeekStat(state.overdueCount.toString(), "просрочено")
                        stats.forEachIndexed { index, stat ->
                            Column(Modifier.weight(1f).fillMaxHeight().background(colors.surfaceRaised, AssisterTheme.shapes.card)
                                .border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.card).padding(AssisterSpacing.s)) {
                                Text(stat.value, style = AssisterTheme.typography.number, color = when (index) { 1 -> colors.accent; 2 -> colors.warning; 3 -> colors.danger; else -> colors.textPrimary })
                                Text(stat.label, style = AssisterTheme.typography.caption, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Text(if (state.hideCompleted) "Показать выполненные" else "Скрыть выполненные",
                        Modifier.heightIn(min = AssisterSizes.Android.touchTarget).clickable(enabled = !state.filterBusy, role = Role.Button) {
                            onIntent(MyWeekIntent.SetHideCompleted(!state.hideCompleted))
                        }.wrapContentHeight(Alignment.CenterVertically), style = AssisterTheme.typography.caption, color = colors.textSecondary)
                    state.summary.forecast?.let { forecast ->
                        var expanded by rememberSaveable { mutableStateOf(false) }
                        Column {
                            Text(if (expanded) "Скрыть прогноз закрытия" else "Прогноз закрытия", Modifier.heightIn(min = AssisterSizes.Android.touchTarget)
                                .clickable(role = Role.Button) { expanded = !expanded }.wrapContentHeight(Alignment.CenterVertically),
                                style = AssisterTheme.typography.caption, color = colors.textPrimary)
                            if (expanded) {
                                Text(forecast.title, style = AssisterTheme.typography.meta, color = colors.textSecondary)
                                Text(forecast.lead, style = AssisterTheme.typography.body, color = colors.textSecondary)
                                forecast.lines.forEach { Text(it, style = AssisterTheme.typography.body, color = colors.textPrimary) }
                            }
                        }
                    }
                }
            }
            state.fridayReview?.let { review ->
                item(key = "friday-review") {
                    FridayReviewSection(review, onIntent, compact = true, modifier = Modifier.padding(horizontal = AssisterSpacing.xl))
                }
            }
            if (state.groups.isEmpty()) item(key = "empty") {
                Text("На этой неделе пока нет карточек", Modifier.padding(AssisterSpacing.xl), style = AssisterTheme.typography.body, color = colors.textSecondary)
            }
            state.groups.forEach { group ->
                item(key = "group:${group.projectId}") {
                    Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Desktop.quickAddButton).padding(horizontal = AssisterSpacing.xl),
                        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(projectColor(group.color), CircleShape))
                        Text(group.name.uppercase(), Modifier.weight(1f), style = AssisterTheme.typography.columnTitle, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(group.progress, style = AssisterTheme.typography.meta, color = colors.textSecondary)
                    }
                }
                items(group.cards, key = { "card:${it.id}" }) { card -> AndroidMyWeekCard(card, onIntent) }
                if (group.hiddenDone > 0) item(key = "done:${group.projectId}") {
                    Text(if (group.expanded) "Свернуть выполненные" else "+ ${group.hiddenDone} выполнено",
                        Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                            .clickable(role = Role.Button) { onIntent(MyWeekIntent.ToggleDone(group.projectId)) }
                            .padding(horizontal = AssisterSpacing.xl).wrapContentHeight(Alignment.CenterVertically),
                        style = AssisterTheme.typography.caption, color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun AndroidMyWeekCard(card: MyWeekCardItem, onIntent: (MyWeekIntent) -> Unit) {
    val colors = AssisterTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.listRow), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Выполнено: ${card.title}" }
            .toggleable(card.isDone, enabled = !card.statusSaving, role = Role.Checkbox) { onIntent(MyWeekIntent.SetCardDone(card.id, it)) }, contentAlignment = Alignment.Center) {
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
        }
        Column(Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget).clickable(role = Role.Button) { onIntent(MyWeekIntent.OpenCard(card.id)) }
            .padding(vertical = AssisterSpacing.s, horizontal = AssisterSpacing.xs), verticalArrangement = Arrangement.Center) {
            Text(card.title, style = AssisterTheme.typography.body, color = if (card.isDone) colors.textDone else colors.textPrimary,
                textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None, maxLines = 3, overflow = TextOverflow.Ellipsis)
            AssisterCardMeta(cardMetaParts(card.deadline, card.isOverdue, card.isDone, card.checklistDone, card.checklistTotal, card.commentCount, card.carryCount), card.isDone)
            if (card.statusError) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
        }
    }
}
