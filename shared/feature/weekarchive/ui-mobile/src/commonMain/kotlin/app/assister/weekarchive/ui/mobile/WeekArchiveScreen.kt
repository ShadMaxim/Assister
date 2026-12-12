package app.assister.weekarchive.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import app.assister.core.ui.theme.AssisterRadius
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.weekarchive.api.WeekArchiveState
import app.assister.weekarchive.ui.ArchiveWeekPicker
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.weekarchive.ui.preview.previewWeekArchive

@Composable
internal fun WeekArchiveScreen(state: WeekArchiveState, onSelectWeek: (String) -> Unit, onSelectCard: (String) -> Unit, onReturnCard: () -> Unit, onProjects: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val type = AssisterTheme.typography
    var query by rememberSaveable { mutableStateOf("") }
    val cards = state.cards.filter { it.title.contains(query, ignoreCase = true) }
    Column(modifier.fillMaxSize().background(colors.bgBase)) {
        Row(Modifier.fillMaxWidth().padding(start = AssisterSpacing.xl, top = AssisterSpacing.s, end = AssisterSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = onProjects).padding(vertical = AssisterSpacing.s)) {
                Text("Архив · ${state.projectName} ▾", style = type.screenTitle, color = colors.textPrimary)
                Text("пустые недели скрыты", style = type.meta, color = colors.textMuted)
            }
            Text("⌕", Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Поиск в архиве" }, style = type.screenTitle, color = colors.textPrimary)
        }
        if (state.isInbox) {
            ArchiveWeekPicker(
                weeks = state.weeks,
                selectedWeek = state.selectedWeek,
                onSelectWeek = onSelectWeek,
                modifier = Modifier.fillMaxWidth().padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s),
            )
        } else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                state.weeks.forEach { week ->
                    val selected = week.start == state.selectedWeek
                    Column(Modifier.height(AssisterSizes.Android.touchTarget).background(if (selected) colors.chipSelected else colors.bgBase, RoundedCornerShape(AssisterRadius.item)).border(AssisterSizes.Stroke.hairline, if (selected) colors.chipSelectedBorder else colors.borderDefault, RoundedCornerShape(AssisterRadius.item)).selectable(selected = selected, role = Role.Tab) { onSelectWeek(week.start) }.padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.xs), verticalArrangement = Arrangement.Center) {
                        Text(if (selected) "${week.dates}  ✓" else week.dates, style = type.bodyStrong, color = colors.textPrimary, maxLines = 1)
                    }
                }
            }
        }
        state.weeks.firstOrNull { it.start == state.selectedWeek }?.let { week ->
            Row(Modifier.fillMaxWidth().padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.xs), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                ArchiveTag("закрыто ${week.archived}", colors.accent.copy(alpha = .14f), colors.accent)
                if (!state.isInbox) { ArchiveTag("перенесено ${week.carried}", colors.warning.copy(alpha = .14f), colors.warning); ArchiveTag("из плана ${week.raised}", colors.surfaceRaised, colors.textSecondary) }
            }
        }
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.s),
            textStyle = type.body.copy(color = colors.textPrimary),
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Text),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.item).padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.s)) {
                    if (query.isEmpty()) Text("Поиск в архиве", style = type.body, color = colors.textMuted)
                    field()
                }
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.loading -> Text("Загрузка…", Modifier.padding(AssisterSpacing.xl), style = type.body, color = colors.textMuted)
                state.error -> Text("Не удалось загрузить архив.", Modifier.padding(AssisterSpacing.xl), style = type.body, color = colors.danger)
                state.weeks.isEmpty() -> Text(if (state.isInbox) "В архиве входящих пока нет закрытых карточек" else "В архиве проекта пока нет закрытых карточек", Modifier.padding(AssisterSpacing.xl), style = type.body, color = colors.textMuted)
                cards.isEmpty() -> Text("По запросу ничего не найдено", Modifier.padding(AssisterSpacing.xl), style = type.body, color = colors.textMuted)
                else -> LazyColumn(Modifier.fillMaxSize()) { items(cards, key = { it.id }) { card ->
                    val selected = card.id == state.selectedCard
                    Column(Modifier.fillMaxWidth().background(if (selected) colors.surfaceSelected else colors.bgBase).clickable(role = Role.Button) { onSelectCard(card.id) }.padding(horizontal = AssisterSpacing.xl, vertical = AssisterSpacing.m)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { Text("✓", Modifier.size(AssisterSizes.Android.checkbox), color = colors.textSecondary); Column(Modifier.weight(1f).padding(start = AssisterSpacing.m)) { Text(card.title, style = type.body, color = colors.textPrimary); Text(listOfNotNull(card.doneAt?.let { "выполнено $it" }, card.carryCount.takeIf { it > 0 }?.let { "↻$it" }).joinToString(" · "), style = type.meta, color = colors.textMuted) } }
                        if (selected) { Text(state.returnHint ?: "Карточка вернётся в текущую неделю. Прошлое выполнение останется в истории.", Modifier.padding(start = AssisterSpacing.xl + AssisterSpacing.m, top = AssisterSpacing.s), style = type.caption, color = colors.textSecondary); Text(if (state.returning) "Возвращаем…" else "Вернуть в работу", Modifier.padding(start = AssisterSpacing.xl + AssisterSpacing.m, top = AssisterSpacing.s).clickable(enabled = state.returnEnabled, role = Role.Button, onClick = onReturnCard), style = type.bodyStrong, color = if (state.returnEnabled) colors.accent else colors.textMuted); state.returnMessage?.let { Text(it, Modifier.padding(start = AssisterSpacing.xl + AssisterSpacing.m, top = AssisterSpacing.xs), style = type.caption, color = colors.danger) } }
                    }
                } }
            }
        }
    }
}

@Composable
private fun WeekArchiveScreenPreview(state: WeekArchiveState) {
    AssisterMobilePreview { WeekArchiveScreen(state, {}, {}, {}, {}, Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Архив проекта", widthDp = 412, heightDp = 915)
private fun WeekArchiveScreen_ContentPreview() = WeekArchiveScreenPreview(state = previewWeekArchive)

@Composable
@Preview(name = "Архив входящих", widthDp = 412, heightDp = 915)
private fun WeekArchiveScreen_InboxPreview() = WeekArchiveScreenPreview(
    state = previewWeekArchive.copy(projectName = "Входящие", isInbox = true, selectedCard = null)
)

@Composable
@Preview(name = "Возвращаем", widthDp = 412, heightDp = 915)
private fun WeekArchiveScreen_ReturningPreview() = WeekArchiveScreenPreview(
    state = previewWeekArchive.copy(returning = true, returnEnabled = false)
)

@Composable
@Preview(name = "Ошибка возврата", widthDp = 412, heightDp = 915)
private fun WeekArchiveScreen_ReturnErrorPreview() = WeekArchiveScreenPreview(
    state = previewWeekArchive.copy(returnMessage = "Не удалось вернуть карточку. Попробуйте ещё раз.")
)

@Composable
@Preview(name = "Нет карточек недели", widthDp = 412, heightDp = 915)
private fun WeekArchiveScreen_NoCardsPreview() = WeekArchiveScreenPreview(
    state = previewWeekArchive.copy(cards = emptyList(), selectedCard = null)
)

@Composable
@Preview(name = "Пустой архив", widthDp = 412, heightDp = 915)
private fun WeekArchiveScreen_EmptyPreview() = WeekArchiveScreenPreview(
    state = WeekArchiveState("Android", loading = false)
)

@Composable
@Preview(name = "Загрузка", widthDp = 412, heightDp = 915)
private fun WeekArchiveScreen_LoadingPreview() = WeekArchiveScreenPreview(
    state = WeekArchiveState("Android")
)

@Composable
@Preview(name = "Ошибка", widthDp = 412, heightDp = 915)
private fun WeekArchiveScreen_ErrorPreview() = WeekArchiveScreenPreview(
    state = WeekArchiveState(projectName = "Android", loading = false, error = true)
)
