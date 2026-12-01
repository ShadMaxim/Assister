package app.assister.root.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.api.WeekArchiveComponent
import app.assister.root.api.WeekArchiveState

@Composable
internal fun WeekArchiveContent(component: WeekArchiveComponent, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    WeekArchiveScreen(state, component::selectWeek, onBack, modifier, component::selectCard, component::returnCard)
}

@Composable
internal fun WeekArchiveScreen(
    state: WeekArchiveState,
    onSelect: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectCard: (String) -> Unit = {},
    onReturnCard: () -> Unit = {},
) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    Row(modifier.background(colors.bgBase)) {
        Column(
            Modifier.width(AssisterSizes.Desktop.sidebar).fillMaxHeight()
                .background(colors.surfaceSidebar).verticalScroll(rememberScrollState()).padding(AssisterSpacing.m),
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        ) {
            Text("Архив · ${state.projectName}", style = type.bodyStrong, color = colors.textPrimary)
            Text(if (state.isInbox) "← Входящие" else "← Доска", Modifier.clickable(onClick = onBack).padding(AssisterSpacing.s), style = type.body, color = colors.textSecondary)
            state.weeks.forEach { week ->
                Column(
                    Modifier.fillMaxWidth()
                        .background(if (week.start == state.selectedWeek) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                        .clickable { onSelect(week.start) }.padding(AssisterSpacing.s),
                ) {
                    Text(week.dates, style = type.bodyStrong, color = colors.textPrimary)
                    Text(if (state.isInbox) "✓${week.archived}" else "✓${week.archived} · ↻${week.carried} · ↑${week.raised}", style = type.meta, color = colors.textMuted)
                }
            }
        }
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(AssisterSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.m),
        ) {
            when {
                state.loading -> Text("Загрузка…", style = type.body, color = colors.textMuted)
                state.error -> Text("Не удалось загрузить архив.", style = type.body, color = colors.danger)
                state.weeks.isEmpty() -> Text(if (state.isInbox) "В архиве входящих пока нет закрытых карточек" else "В архиве проекта пока нет закрытых карточек", style = type.body, color = colors.textMuted)
                else -> {
                    val week = state.weeks.firstOrNull { it.start == state.selectedWeek }
                    if (week == null) {
                        Text("За выбранную неделю нет архивных карточек", style = type.body, color = colors.textMuted)
                    } else {
                        Text(week.dates, style = type.screenTitle, color = colors.textPrimary)
                        Text(if (state.isInbox) "Закрыто ${week.archived}" else "Закрыто ${week.archived} · Перенесено ${week.carried} · Из плана ${week.raised}", style = type.body, color = colors.textSecondary)
                        state.cards.forEach { card ->
                            val selected = card.id == state.selectedCard
                            Row(Modifier.fillMaxWidth().background(if (selected) colors.surfaceSelected else colors.surfaceRaised, AssisterTheme.shapes.card)
                                .border(AssisterSizes.Stroke.hairline, if (selected) colors.borderStrong else colors.borderDefault, AssisterTheme.shapes.card)
                                .clickable { onSelectCard(card.id) }
                                .padding(AssisterSpacing.m)) {
                                Text(card.title, Modifier.weight(1f), style = type.body, color = colors.textPrimary)
                                val details = listOfNotNull(card.doneAt?.let { "выполнено $it" }, card.carryCount.takeIf { it > 0 }?.let { "↻$it" }).joinToString(" · ")
                                Text(details, style = type.meta, color = colors.textMuted)
                            }
                        }
                        if (state.selectedCard != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (state.returning) "Возвращаем…" else "Вернуть в работу",
                                    Modifier.semantics { contentDescription = "Вернуть в работу" }
                                        .background(if (state.returnEnabled) colors.surfaceSelected else colors.surfaceRaised, AssisterTheme.shapes.item)
                                        .clickable(enabled = state.returnEnabled, role = Role.Button, onClick = onReturnCard)
                                        .padding(AssisterSpacing.s),
                                    style = type.bodyStrong, color = if (state.returnEnabled) colors.textPrimary else colors.textMuted)
                                Text("⇧R", style = type.meta, color = colors.textMuted)
                            }
                            state.returnMessage?.let { Text(it, style = type.caption, color = colors.danger) }
                            state.returnHint?.let {
                                Text("ЧТО СДЕЛАЕТ «ВЕРНУТЬ В РАБОТУ»", style = type.meta, color = colors.textMuted)
                                Text(it, style = type.caption, color = colors.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}
