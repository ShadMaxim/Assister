package app.assister.week.ui.mobile

import app.assister.week.ui.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.week.ui.FridayReviewActions
import app.assister.week.ui.preview.previewFridayReview
import app.assister.week.ui.preview.previewMyWeek
import app.assister.week.ui.preview.previewWeekGroup
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun MyWeekScreen(state: MyWeekUiState, onIntent: (MyWeekIntent) -> Unit, modifier: Modifier = Modifier) {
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
                            Column(
                                modifier = Modifier.weight(1f).fillMaxHeight().background(colors.surfaceRaised, AssisterTheme.shapes.card)
                                    .border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.card).padding(AssisterSpacing.s),
                                content = {
                                Text(stat.value, style = AssisterTheme.typography.number, color = when (index) { 1 -> colors.accent; 2 -> colors.warning; 3 -> colors.danger; else -> colors.textPrimary })
                                Text(stat.label, style = AssisterTheme.typography.caption, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            },
                            )
                        }
                    }
                    Text(
                        text = if (state.hideCompleted) "Показать выполненные" else "Скрыть выполненные",
                        modifier = Modifier.heightIn(min = AssisterSizes.Android.touchTarget).clickable(enabled = !state.filterBusy, role = Role.Button) {
                            onIntent(MyWeekIntent.SetHideCompleted(!state.hideCompleted))
                        }.wrapContentHeight(Alignment.CenterVertically),
                        style = AssisterTheme.typography.caption,
                        color = colors.textSecondary,
                    )
                    state.summary.forecast?.let { forecast ->
                        var expanded by rememberSaveable { mutableStateOf(false) }
                        Column {
                            Text(
                                text = if (expanded) "Скрыть прогноз закрытия" else "Прогноз закрытия",
                                modifier = Modifier.heightIn(min = AssisterSizes.Android.touchTarget)
                                    .clickable(role = Role.Button) { expanded = !expanded }.wrapContentHeight(Alignment.CenterVertically),
                                style = AssisterTheme.typography.caption,
                                color = colors.textPrimary,
                            )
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
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).semantics { stateDescription = if (group.projectExpanded) "Развернут" else "Свернут" }.clickable(role = Role.Button) { onIntent(MyWeekIntent.ToggleProject(group.projectId)) }.padding(horizontal = AssisterSpacing.xl),
                        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
                        verticalAlignment = Alignment.CenterVertically,
                        content = {
                        Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(projectColor(group.color), CircleShape))
                        Text(group.name.uppercase(), Modifier.weight(1f), style = AssisterTheme.typography.columnTitle, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(group.progress, style = AssisterTheme.typography.meta, color = colors.textSecondary)
                        Text(if (group.projectExpanded) "⌃" else "⌄", style = AssisterTheme.typography.body, color = colors.textSecondary)
                    },
                    )
                }
                items(group.cards, key = { "card:${it.id}" }) { card -> Box(Modifier.animateItem()) { AnimatedVisibility(visible = group.projectExpanded, enter = expandVertically(), exit = shrinkVertically()) { Column { MyWeekCard(card, onIntent); if (state.fridayReview != null) FridayReviewActions(card, onIntent, compact = true) } } } }
                if (group.hiddenDone > 0) item(key = "done:${group.projectId}") {
                    AnimatedVisibility(visible = group.projectExpanded, enter = expandVertically(), exit = shrinkVertically()) { Text(
                        text = if (group.expanded) "Свернуть выполненные" else "+ ${group.hiddenDone} выполнено",
                        modifier = Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                            .clickable(role = Role.Button) { onIntent(MyWeekIntent.ToggleDone(group.projectId)) }
                            .padding(horizontal = AssisterSpacing.xl).wrapContentHeight(Alignment.CenterVertically),
                        style = AssisterTheme.typography.caption,
                        color = colors.textSecondary,
                    ) }
                }
            }
        }
    }
}

@Composable
private fun MyWeekScreenPreview(state: MyWeekUiState) {
    AssisterMobilePreview { MyWeekScreen(state, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Неделя", widthDp = 412, heightDp = 915)
private fun MyWeekScreen_ContentPreview() = MyWeekScreenPreview(previewMyWeek.copy(overdueCount = 1))

@Composable
@Preview(name = "Выполненные показаны", widthDp = 412, heightDp = 915)
private fun MyWeekScreen_ExpandedPreview() = MyWeekScreenPreview(previewMyWeek.copy(hideCompleted = false, groups = persistentListOf(previewWeekGroup.copy(expanded = true))))

@Composable
@Preview(name = "Пятничный обзор", widthDp = 412, heightDp = 915)
private fun MyWeekScreen_FridayPreview() = MyWeekScreenPreview(previewMyWeek.copy(fridayReview = previewFridayReview))

@Composable
@Preview(name = "Пустая неделя", widthDp = 412, heightDp = 915)
private fun MyWeekScreen_EmptyPreview() = MyWeekScreenPreview(previewMyWeek.copy(groups = persistentListOf()))

@Composable
@Preview(name = "Загрузка", widthDp = 412, heightDp = 915)
private fun MyWeekScreen_LoadingPreview() = MyWeekScreenPreview(MyWeekUiState.Loading)

@Composable
@Preview(name = "Ошибка", widthDp = 412, heightDp = 915)
private fun MyWeekScreen_ErrorPreview() = MyWeekScreenPreview(MyWeekUiState.Error)
