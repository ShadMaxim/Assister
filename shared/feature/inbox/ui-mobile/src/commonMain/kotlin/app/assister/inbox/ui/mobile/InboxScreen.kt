package app.assister.inbox.ui.mobile

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import app.assister.inbox.ui.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextDecoration
import app.assister.board.api.ProjectColor
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.theme.AssisterRadius
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.*

@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun InboxContent(component: InboxComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    // Системное «назад» сначала отменяет разбор карточки; когда можно отменить, решает компонент.
    BackHandler(enabled = state.triage != null) { component.onIntent(InboxIntent.Back) }
    InboxScreen(state, component::onIntent, { component.onIntent(InboxIntent.ShowArchive) }, modifier)
}

@Composable
internal fun InboxScreen(state: InboxUiState, onIntent: (InboxIntent) -> Unit, onArchive: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    LaunchedEffect(state.selectedCardId, state.cards.map { it.id }, state.triage?.cardId, state.loading, state.loadFailed) {
        val visibleCards = state.cards.filterNot { it.id == state.triage?.cardId }
        val cardIndex = visibleCards.indexOfFirst { it.id == state.selectedCardId }
        if (cardIndex >= 0) {
            val prefix = 1 + (if (state.loading) 1 else 0) + (if (state.loadFailed) 1 else 0) + (if (state.triage != null) 1 else 0)
            listState.scrollToItem(prefix + cardIndex)
        }
    }
    Box(modifier.fillMaxSize().imePadding().background(colors.bgBase)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth().padding(AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    Text("Входящие", style = AssisterTheme.typography.screenTitle, color = colors.textPrimary)
                    state.openCount?.let { Text("$it открыто · без проекта и колонки", style = AssisterTheme.typography.meta, color = colors.textSecondary) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                        AssisterTextField(state.draft, { onIntent(InboxIntent.EditDraft(it)) }, "Записать во входящие", { onIntent(InboxIntent.Submit) },
                            Modifier.weight(1f).semantics { contentDescription = "Новая задача во входящие" }, readOnly = state.adding)
                        Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Добавить задачу во входящие" }
                            .clickable(enabled = !state.adding && state.draft.isNotBlank(), role = Role.Button) { onIntent(InboxIntent.Submit) }, contentAlignment = Alignment.Center) {
                            Text("+", style = AssisterTheme.typography.screenTitle, color = colors.accent)
                        }
                    }
                    if (state.adding) Text("Сохранение…", style = AssisterTheme.typography.caption, color = colors.textSecondary)
                    if (state.addFailed) Text("Не удалось записать задачу. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
                    Text("Архив входящих", Modifier.heightIn(min = AssisterSizes.Android.touchTarget).clickable(role = Role.Button, onClick = onArchive)
                        .wrapContentHeight(Alignment.CenterVertically), style = AssisterTheme.typography.caption, color = colors.textSecondary)
                }
            }
            if (state.loading) item(key = "loading") { AssisterStateMessage("Загрузка входящих…", Modifier.padding(AssisterSpacing.xl)) }
            if (state.loadFailed) item(key = "error") { AssisterStateMessage("Не удалось загрузить входящие", Modifier.padding(AssisterSpacing.xl)) { onIntent(InboxIntent.Retry) } }
            state.triage?.let { triage -> item(key = "triage:${triage.cardId}") { InboxTriage(triage, onIntent, { focus.clearFocus() }) } }
            if (!state.loading && !state.loadFailed && state.cards.isEmpty()) item(key = "empty") {
                AssisterStateMessage("Во входящих пока нет задач", Modifier.padding(AssisterSpacing.xl))
            }
            items(state.cards.filterNot { it.id == state.triage?.cardId }, key = { "card:${it.id}" }) { card ->
                InboxRow(card, selected = card.id == state.selectedCardId, enabled = state.triage?.saving != true, onIntent = onIntent)
            }
            item(key = "bottom") { Spacer(Modifier.height(AssisterSpacing.xxl)) }
        }
        state.undoNotice?.let { notice ->
            AssisterUndoNotice(notice.message, { onIntent(InboxIntent.UndoMove(notice.id)) }, Modifier.align(Alignment.BottomCenter).padding(AssisterSpacing.xl), notice.destination, notice.busy, notice.error)
        }
    }
}

@Composable
private fun InboxRow(card: InboxCardItem, selected: Boolean, enabled: Boolean, onIntent: (InboxIntent) -> Unit) {
    val colors = AssisterTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.projectRow)
        .background(if (selected) colors.surfaceSelected else colors.bgBase).semantics { this.selected = selected }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(AssisterSizes.Android.touchTarget).semantics { contentDescription = "Выполнено: ${card.title}" }
            .toggleable(card.isDone, enabled = enabled && !card.statusSaving, role = Role.Checkbox) { onIntent(InboxIntent.SetDone(card.id, it)) }, contentAlignment = Alignment.Center) {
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
        Column(Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget).clickable(enabled = enabled, role = Role.Button) { onIntent(InboxIntent.OpenTriage(card.id)) }
            .padding(vertical = AssisterSpacing.s, horizontal = AssisterSpacing.xs), verticalArrangement = Arrangement.Center) {
            Text(card.title, style = AssisterTheme.typography.body, color = if (card.isDone) colors.textDone else colors.textPrimary,
                textDecoration = if (card.isDone) TextDecoration.LineThrough else TextDecoration.None)
            Text(card.metadata, style = AssisterTheme.typography.meta, color = colors.textSecondary)
            if (card.statusFailed) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = AssisterTheme.typography.caption, color = colors.danger)
        }
        Text("разобрать ›", Modifier.clickable(enabled = enabled, role = Role.Button) { onIntent(InboxIntent.OpenTriage(card.id)) }
            .padding(AssisterSpacing.s), style = AssisterTheme.typography.meta, color = colors.textSecondary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InboxTriage(triage: InboxTriageItem, onIntent: (InboxIntent) -> Unit, onDeadlineDone: () -> Unit) {
    val colors = AssisterTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.surfaceRaised).padding(AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.toast)) {
        Column {
            Text(triage.cardTitle, style = AssisterTheme.typography.bodyStrong, color = colors.textPrimary)
            Text(triage.source, style = AssisterTheme.typography.meta, color = colors.textSecondary)
        }
        Text("В ПРОЕКТ", style = AssisterTheme.typography.meta, color = colors.textSecondary)
        if (triage.projects.isEmpty() && !triage.destinationsFailed) Text(if (triage.destinationsLoading) "Загрузка проектов…" else "Нет активных проектов", style = AssisterTheme.typography.caption, color = colors.textSecondary)
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
            triage.projects.forEach { project ->
                val projects = colors.projects
                val dot = when (project.color) { ProjectColor.Green -> projects.green; ProjectColor.Blue -> projects.blue; ProjectColor.Yellow -> projects.yellow; ProjectColor.Pink -> projects.pink; ProjectColor.Violet -> projects.violet; ProjectColor.Teal -> projects.teal }
                InboxChip(project.name, project.isSelected, !triage.saving, { onIntent(InboxIntent.ChooseProject(project.id)) }, dot)
            }
        }
        if (triage.projectSelected) {
            Text("КОЛОНКА", style = AssisterTheme.typography.meta, color = colors.textSecondary)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset)) {
                triage.columns.forEach { column -> InboxChip(column.title, column.selected, !triage.saving, { onIntent(InboxIntent.ChooseColumn(column.id)) }) }
            }
        }
        if (triage.destinationsLoading) Text("Загрузка…", style = AssisterTheme.typography.caption, color = colors.textSecondary)
        if (triage.destinationsFailed) AssisterStateMessage("Не удалось загрузить проект или колонки", onRetry = { onIntent(InboxIntent.RetryDestinations) })
        Text("ДЕДЛАЙН", style = AssisterTheme.typography.meta, color = colors.textSecondary)
        AssisterTextField(triage.deadline, { onIntent(InboxIntent.EditDeadline(it)) }, "ДД.ММ.ГГГГ", onDeadlineDone,
            Modifier.fillMaxWidth().semantics { contentDescription = "Дедлайн" }, readOnly = triage.saving)
        if (triage.deadlineInvalid) Text("Укажите дату в формате ДД.ММ.ГГГГ", style = AssisterTheme.typography.caption, color = colors.danger)
        triage.error?.let { Text(it, style = AssisterTheme.typography.caption, color = colors.danger) }
        if (triage.saving) Text("Сохранение…", style = AssisterTheme.typography.caption, color = colors.textSecondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            InboxTriageAction("Оставить", !triage.saving, false, Modifier.weight(1f).heightIn(min = AssisterSizes.Android.touchTarget)) { onIntent(InboxIntent.KeepInInbox) }
            InboxTriageAction("Переместить", triage.canMove, true, Modifier.weight(1.4f).heightIn(min = AssisterSizes.Android.touchTarget)) { onIntent(InboxIntent.MoveToProject) }
        }
    }
}

@Composable
private fun InboxChip(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit, dot: androidx.compose.ui.graphics.Color? = null) {
    val colors = AssisterTheme.colors
    Row(Modifier.heightIn(min = AssisterSizes.Android.touchTarget).background(if (selected) colors.accent else colors.surfaceRaised, CircleShape)
        .border(AssisterSizes.Stroke.hairline, if (selected) colors.accent else colors.borderStrong, CircleShape)
        .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick).padding(horizontal = AssisterSpacing.toast),
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset), verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(dot, CircleShape))
        Text(text, style = AssisterTheme.typography.body, color = if (selected) colors.onAccent else colors.textPrimary)
    }
}
