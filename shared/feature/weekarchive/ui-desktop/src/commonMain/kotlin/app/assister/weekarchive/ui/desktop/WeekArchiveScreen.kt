package app.assister.weekarchive.ui.desktop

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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.weekarchive.api.WeekArchiveState
import app.assister.weekarchive.ui.ArchiveWeekPicker
import app.assister.weekarchive.ui.preview.previewWeekArchive

private object WeekArchiveScreenDimens {
    val sidebar = AssisterSizes.Desktop.sidebar
    val spacingM = AssisterSpacing.m
    val spacingS = AssisterSpacing.s
    val spacingXl = AssisterSpacing.xl
    val hairlineStroke = AssisterSizes.Stroke.hairline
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
    val selectedCardRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(state.selectedCard) {
        if (state.selectedCard != null) selectedCardRequester.bringIntoView()
    }
    Row(modifier.background(colors.bgBase)) {
        Column(
            modifier = Modifier.width(WeekArchiveScreenDimens.sidebar).fillMaxHeight()
                .background(colors.surfaceSidebar).verticalScroll(rememberScrollState()).padding(WeekArchiveScreenDimens.spacingM),
            verticalArrangement = Arrangement.spacedBy(WeekArchiveScreenDimens.spacingS),
            content = {
                Text("Архив · ${state.projectName}", style = type.bodyStrong, color = colors.textPrimary)
                Text(if (state.isInbox) "← Входящие" else "← Доска", Modifier.clickable(onClick = onBack).padding(WeekArchiveScreenDimens.spacingS), style = type.body, color = colors.textSecondary)
                if (state.isInbox) {
                    ArchiveWeekPicker(state.weeks, state.selectedWeek, onSelect, Modifier.fillMaxWidth())
                } else {
                    state.weeks.forEach { week ->
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .background(if (week.start == state.selectedWeek) colors.surfaceSelected else colors.surfaceSidebar, AssisterTheme.shapes.item)
                                .clickable { onSelect(week.start) }.padding(WeekArchiveScreenDimens.spacingS),
                            content = {
                                Text(week.dates, style = type.bodyStrong, color = colors.textPrimary)
                                Text(if (state.isInbox) "✓${week.archived}" else "✓${week.archived} · ↻${week.carried} · ↑${week.raised}", style = type.meta, color = colors.textMuted)
                            },
                        )
                    }
                }
            },
        )
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(WeekArchiveScreenDimens.spacingXl),
            verticalArrangement = Arrangement.spacedBy(WeekArchiveScreenDimens.spacingM),
            content = {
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
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .then(if (selected) Modifier.bringIntoViewRequester(selectedCardRequester) else Modifier)
                                        .semantics { this.selected = selected }
                                        .background(if (selected) colors.surfaceSelected else colors.surfaceRaised, AssisterTheme.shapes.card)
                                        .border(WeekArchiveScreenDimens.hairlineStroke, if (selected) colors.borderStrong else colors.borderDefault, AssisterTheme.shapes.card)
                                        .clickable { onSelectCard(card.id) }
                                        .padding(WeekArchiveScreenDimens.spacingM),
                                    content = {
                                    Text(card.title, Modifier.weight(1f), style = type.body, color = colors.textPrimary)
                                    val details = listOfNotNull(card.doneAt?.let { "выполнено $it" }, card.carryCount.takeIf { it > 0 }?.let { "↻$it" }).joinToString(" · ")
                                    Text(details, style = type.meta, color = colors.textMuted)
                                },
                                )
                            }
                            if (state.selectedCard != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(WeekArchiveScreenDimens.spacingS), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (state.returning) "Возвращаем…" else "Вернуть в работу",
                                        modifier = Modifier.semantics { contentDescription = "Вернуть в работу" }
                                            .background(if (state.returnEnabled) colors.surfaceSelected else colors.surfaceRaised, AssisterTheme.shapes.item)
                                            .clickable(enabled = state.returnEnabled, role = Role.Button, onClick = onReturnCard)
                                            .padding(WeekArchiveScreenDimens.spacingS),
                                        style = type.bodyStrong,
                                        color = if (state.returnEnabled) colors.textPrimary else colors.textMuted,
                                    )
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
            },
        )
    }
}

@Composable
@Preview(name = "Архив недели", widthDp = 900, heightDp = 590)
private fun WeekArchiveScreen_ProjectPreview() {
    AssisterPreview(padding = 0.dp) {
        WeekArchiveScreen(previewWeekArchive, {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Архив Входящих", widthDp = 900, heightDp = 590)
private fun WeekArchiveScreen_InboxPreview() {
    AssisterPreview(padding = 0.dp) {
        WeekArchiveScreen(previewWeekArchive.copy(projectName = "Входящие", isInbox = true), {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Недель ещё нет", widthDp = 900, heightDp = 590)
private fun WeekArchiveScreen_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        WeekArchiveScreen(WeekArchiveState("Android", loading = false), {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Ошибка загрузки", widthDp = 900, heightDp = 590)
private fun WeekArchiveScreen_ErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        WeekArchiveScreen(WeekArchiveState("Android", loading = false, error = true), {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
private fun WeekArchiveScreenStatePreview(state: WeekArchiveState) {
    AssisterPreview(padding = 0.dp) { WeekArchiveScreen(state, {}, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Загрузка", widthDp = 900, heightDp = 590)
private fun WeekArchiveScreen_LoadingPreview() = WeekArchiveScreenStatePreview(WeekArchiveState("Android"))

@Composable
@Preview(name = "Карточка не выбрана", widthDp = 900, heightDp = 590)
private fun WeekArchiveScreen_NoSelectionPreview() = WeekArchiveScreenStatePreview(previewWeekArchive.copy(selectedCard = null, returnEnabled = false))

@Composable
@Preview(name = "Возвращаем", widthDp = 900, heightDp = 590)
private fun WeekArchiveScreen_ReturningPreview() = WeekArchiveScreenStatePreview(previewWeekArchive.copy(returning = true, returnEnabled = false))

@Composable
@Preview(name = "Ошибка возврата", widthDp = 900, heightDp = 590)
private fun WeekArchiveScreen_ReturnErrorPreview() = WeekArchiveScreenStatePreview(previewWeekArchive.copy(returnMessage = "Не удалось вернуть карточку. Попробуйте ещё раз."))

@Composable
@Preview(name = "Неделя без карточек", widthDp = 900, heightDp = 590)
private fun WeekArchiveScreen_NoCardsPreview() = WeekArchiveScreenStatePreview(previewWeekArchive.copy(cards = emptyList(), selectedCard = null))
