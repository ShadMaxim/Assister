package app.assister.week.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import app.assister.board.api.ProjectColor
import app.assister.core.ui.components.AssisterCardMeta
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.cardMetaParts
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.week.api.MyWeekCardItem
import app.assister.week.api.MyWeekComponent
import app.assister.week.api.MyWeekGroupItem
import app.assister.week.api.MyWeekIntent
import app.assister.week.api.MyWeekSummaryItem
import app.assister.week.api.MyWeekUiState

@Composable
fun MyWeekContent(component: MyWeekComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    MyWeekScreen(state, component::onIntent, modifier)
}

@Composable
fun MyWeekScreen(state: MyWeekUiState, onIntent: (MyWeekIntent) -> Unit, modifier: Modifier = Modifier) {
    val screenModifier = modifier.background(AssisterTheme.colors.bgBase)
    when (state) {
        MyWeekUiState.Loading -> AssisterStateMessage("Загрузка недели…", screenModifier)
        MyWeekUiState.Error -> AssisterStateMessage("Не удалось загрузить неделю", screenModifier, onRetry = { onIntent(MyWeekIntent.Retry) })
        is MyWeekUiState.Content -> Row(screenModifier) {
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())
                    .padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.l),
                verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l),
            ) {
                Header(state, onIntent)
                if (state.groups.isEmpty()) {
                    Text("На этой неделе пока нет карточек", style = AssisterTheme.typography.body, color = AssisterTheme.colors.textMuted)
                }
                state.groups.forEach { group -> Group(group, state.selectedCardId, onIntent) }
            }
            Summary(state.summary)
        }
    }
}

@Composable
private fun Header(state: MyWeekUiState.Content, onIntent: (MyWeekIntent) -> Unit) {
    val colors = AssisterTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
        Text("Моя неделя", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
        Text(state.header, Modifier.weight(1f), style = AssisterTheme.typography.meta, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (state.hideCompleted) "Показать выполненные" else "Скрыть выполненные",
            Modifier.border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.item)
                .clickable(enabled = !state.filterBusy, role = Role.Button) { onIntent(MyWeekIntent.SetHideCompleted(!state.hideCompleted)) }
                .padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.xs),
            style = AssisterTheme.typography.caption, color = colors.textPrimary)
    }
}

@Composable
private fun Group(group: MyWeekGroupItem, selectedCardId: String?, onIntent: (MyWeekIntent) -> Unit) {
    val colors = AssisterTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
            modifier = Modifier.padding(bottom = AssisterSpacing.xs)) {
            Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(projectColor(group.color), CircleShape))
            Text(group.name, Modifier.weight(1f), style = AssisterTheme.typography.columnTitle, color = colors.textPrimary)
            Text(group.progress, style = AssisterTheme.typography.meta, color = colors.textMuted)
        }
        group.cards.forEach { card -> androidx.compose.runtime.key(card.id) { CardRow(card, card.id == selectedCardId, onIntent) } }
        if (group.hiddenDone > 0) {
            Text(if (group.expanded) "Свернуть выполненные" else "+ ${group.hiddenDone} выполнено",
                Modifier.clickable(role = Role.Button) { onIntent(MyWeekIntent.ToggleDone(group.projectId)) }.padding(AssisterSpacing.s),
                style = AssisterTheme.typography.caption, color = colors.textMuted)
        }
    }
}

@Composable
private fun CardRow(card: MyWeekCardItem, selected: Boolean, onIntent: (MyWeekIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.card
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) colors.surfaceSelected else colors.surfaceRaised, shape)
            .border(AssisterSizes.Stroke.hairline, if (selected) colors.accent else colors.borderDefault, shape)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button) { onIntent(MyWeekIntent.OpenCard(card.id)) }
            .padding(AssisterSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        verticalAlignment = Alignment.Top,
    ) {
        AssisterCheckbox(card.isDone, { onIntent(MyWeekIntent.SetCardDone(card.id, it)) },
            Modifier.padding(top = AssisterSizes.Stroke.progress), enabled = !card.statusSaving)
        Column(Modifier.weight(1f)) {
            Text(card.title, style = AssisterTheme.typography.listTitle, maxLines = 3, overflow = TextOverflow.Ellipsis,
                color = if (card.isDone) colors.textDone else colors.textPrimary,
                textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None)
            AssisterCardMeta(cardMetaParts(card.deadline, card.isOverdue, card.isDone, card.checklistDone, card.checklistTotal,
                card.commentCount, card.carryCount), card.isDone)
            if (card.statusError) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
        }
        if (selected) Text("↵ открыть в проекте", Modifier.semantics { contentDescription = "Открыть в проекте" },
            style = AssisterTheme.typography.meta, color = colors.textMuted)
    }
}

@Composable
private fun Summary(summary: MyWeekSummaryItem) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Column(
        Modifier.width(AssisterSizes.Desktop.cardPanel).fillMaxHeight().background(colors.surfaceSidebar)
            .verticalScroll(rememberScrollState()).padding(AssisterSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AssisterSpacing.l),
    ) {
        Column {
            Text(summary.weekTitle, style = type.meta, color = colors.textMuted)
            Text(summary.dates, style = type.panelTitle, color = colors.textPrimary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            summary.stats.forEach { stat ->
                Column(Modifier.weight(1f).background(colors.surfaceRaised, AssisterTheme.shapes.card).padding(AssisterSpacing.m)) {
                    Text(stat.value, style = type.number, color = colors.textPrimary)
                    Text(stat.label, style = type.caption, color = colors.textMuted)
                }
            }
        }
        if (summary.projects.isNotEmpty()) {
            Text("ПО ПРОЕКТАМ", style = type.meta, color = colors.textMuted)
            summary.projects.forEach { bar ->
                Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                    Row {
                        Text(bar.name, Modifier.weight(1f), style = type.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(bar.value, style = type.meta, color = colors.textMuted)
                    }
                    Box(Modifier.fillMaxWidth().height(AssisterSizes.Stroke.progress).background(colors.borderDefault)) {
                        Box(Modifier.fillMaxWidth(bar.progress).height(AssisterSizes.Stroke.progress).background(projectColor(bar.color)))
                    }
                }
            }
        }
        summary.forecast?.let { forecast ->
            Column(
                Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card).padding(AssisterSpacing.m),
                verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs),
            ) {
                Text(forecast.title, style = type.meta, color = colors.textMuted)
                Text(forecast.lead, style = type.body, color = colors.textSecondary)
                forecast.lines.forEach { line -> Text(line, style = type.body, color = colors.textPrimary) }
            }
        }
    }
}

@Composable
private fun projectColor(color: ProjectColor): Color {
    val projects = AssisterTheme.colors.projects
    return when (color) {
        ProjectColor.Green -> projects.green
        ProjectColor.Blue -> projects.blue
        ProjectColor.Yellow -> projects.yellow
        ProjectColor.Pink -> projects.pink
        ProjectColor.Violet -> projects.violet
        ProjectColor.Teal -> projects.teal
    }
}
