package app.assister.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.BoardIntent
import app.assister.board.api.CardDetailsItem
import app.assister.board.api.UndoNoticeItem
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.time.parseCardDeadlineInput
import app.assister.core.time.parseIsoCardDeadline
import app.assister.core.time.formatCardDeadlineInput
import app.assister.core.ui.components.DeadlinePickerButton
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object CardDetailsPanelDimens {
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingXl = AssisterSpacing.xl
    val spacingS = AssisterSpacing.s
    val navItem = AssisterSizes.Desktop.navItem
    val spacingXs = AssisterSpacing.xs
    val spacingM = AssisterSpacing.m
}

@Composable
fun CardDetailsPanel(card: CardDetailsItem, onClose: () -> Unit, onDeadline: (String?) -> Unit, onTitle: (String) -> Unit, onDescription: (String) -> Unit, onChecklistIntent: (BoardIntent) -> Unit, undoNotice: UndoNoticeItem? = null, autoEditDeadline: Boolean = false, autoComment: Boolean = false, onCommentVoice: ((String, (String) -> Unit) -> Unit)? = null, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val focus = remember { FocusRequester() }
    val deadlineFocus = remember { FocusRequester() }
    var confirmDelete by rememberSaveable(card.id) { mutableStateOf(false) }
    var attemptedDelete by rememberSaveable(card.id) { mutableStateOf(false) }
    var panelFocused by remember { mutableStateOf(false) }
    var commentFocusRequest by remember { mutableStateOf(0) }
    var editing by remember(card.id) { mutableStateOf(false) }
    var draft by remember(card.id) { mutableStateOf("") }
    var invalid by remember(card.id) { mutableStateOf(false) }
    var pending by remember(card.id) { mutableStateOf(false) }
    var submitted by remember(card.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(card.deadline, card.deadlineSaving, card.deadlineError, pending) {
        if (pending && !card.deadlineSaving && !card.deadlineError && card.deadline == submitted) {
            editing = false; pending = false
        }
    }
    LaunchedEffect(card.id, autoEditDeadline) {
        if (autoEditDeadline) {
            draft = card.deadline?.let(::displayDeadline) ?: ""; invalid = false; pending = false; editing = true
        } else if (!autoComment) focus.requestFocus()
    }
    LaunchedEffect(editing) { if (editing) deadlineFocus.requestFocus() }
    Box(
        modifier = modifier.fillMaxHeight().background(colors.surfaceSidebar).onKeyEvent { event ->
            if (panelFocused && undoShortcut(event, undoNotice, onChecklistIntent)) true
            else if (panelFocused && event.type == KeyEventType.KeyDown && !event.isShiftPressed && !event.isAltPressed && !event.isCtrlPressed && !event.isMetaPressed) {
                when (event.key) {
                    Key.C -> { commentFocusRequest++; true }
                    Key.X -> { if (!card.statusSaving) onChecklistIntent(BoardIntent.SetCardDone(card.id, !card.isDone)); true }
                    else -> false
                }
            } else false
        }.focusRequester(focus).onFocusChanged { panelFocused = it.isFocused }.focusable(),
        content = {
            Box(Modifier.width(CardDetailsPanelDimens.hairlineStroke).fillMaxHeight().background(colors.borderDefault))
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(CardDetailsPanelDimens.spacingXl), verticalArrangement = Arrangement.spacedBy(CardDetailsPanelDimens.spacingXl)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CardDetailsPanelDimens.spacingS)) {
                    Text(
                        text = "${card.projectName} / ${card.columnName}".uppercase(),
                        modifier = Modifier.weight(1f),
                        style = typography.meta,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("Esc", style = typography.meta, color = colors.textMuted)
                    Box(
                        modifier = Modifier.width(CardDetailsPanelDimens.navItem).height(CardDetailsPanelDimens.navItem)
                            .background(colors.surfaceMuted, AssisterTheme.shapes.item)
                            .semantics { contentDescription = "Закрыть карточку" }
                            .clickable(enabled = !card.titleSaving && !card.descriptionSaving, role = Role.Button, onClick = onClose),
                        contentAlignment = Alignment.Center,
                        content = {
                        Text("×", style = typography.bodyStrong, color = colors.textPrimary)
                    },
                    )
                }
                CardEditableField(
                    cardId = card.id,
                    label = "заголовок",
                    value = card.title,
                    multiline = false,
                    saving = card.titleSaving,
                    error = card.titleError,
                    onSave = onTitle,
                    onReturnFocus = { focus.requestFocus() },
                )
                Column(verticalArrangement = Arrangement.spacedBy(CardDetailsPanelDimens.spacingXs)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(CardDetailsPanelDimens.spacingM), verticalAlignment = Alignment.CenterVertically) {
                        Text("статус", style = typography.caption, color = colors.textMuted)
                        AssisterCheckbox(card.isDone, { onChecklistIntent(BoardIntent.SetCardDone(card.id, it)); focus.requestFocus() }, enabled = !card.statusSaving)
                        Text(
                            text = if (card.isDone) "выполнена" else "открыта",
                            modifier = Modifier.semantics { contentDescription = "Изменить статус карточки" }
                                .toggleable(value = card.isDone, enabled = !card.statusSaving, role = Role.Checkbox) { onChecklistIntent(BoardIntent.SetCardDone(card.id, it)); focus.requestFocus() }
                                .padding(CardDetailsPanelDimens.spacingXs),
                            style = typography.caption,
                            color = colors.textPrimary,
                        )
                    }
                    if (card.statusError) Text("Не удалось изменить статус. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
                }
                CardEditableField(
                    cardId = card.id,
                    label = "описание",
                    value = card.description,
                    multiline = true,
                    saving = card.descriptionSaving,
                    error = card.descriptionError,
                    onSave = onDescription,
                    onReturnFocus = { focus.requestFocus() },
                )
                LabelSection(card, onChecklistIntent, returnFocus = { focus.requestFocus() })
                ChecklistSection(card, onChecklistIntent, returnFocus = { focus.requestFocus() })
                CardLinksSection(card, onChecklistIntent, returnFocus = { focus.requestFocus() })
                CardCommentsSection(card, onChecklistIntent, returnFocus = { focus.requestFocus() }, autoFocus = autoComment, focusRequest = commentFocusRequest, onVoice = onCommentVoice)
                Text(
                    text = "Удалить карточку",
                    modifier = Modifier.clickable(enabled = !card.deleting, role = Role.Button) { attemptedDelete = false; confirmDelete = true }
                        .padding(CardDetailsPanelDimens.spacingXs),
                    style = typography.caption,
                    color = colors.danger,
                )
                Column(verticalArrangement = Arrangement.spacedBy(CardDetailsPanelDimens.spacingS)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(CardDetailsPanelDimens.spacingXl), verticalAlignment = Alignment.CenterVertically) {
                        Text("дедлайн", style = typography.caption, color = colors.textMuted)
                        Text(
                            text = card.deadline?.let(::displayDeadline) ?: "не задан",
                            style = typography.caption,
                            color = if (card.isOverdue) colors.danger else colors.textPrimary,
                        )
                        if (card.isOverdue) Text("просрочено", style = typography.caption, color = colors.danger)
                    }
                    if (!editing) {
                        Text(
                            text = "Изменить дату",
                            modifier = Modifier.clickable { draft = card.deadline?.let(::displayDeadline) ?: ""; invalid = false; pending = false; editing = true }
                                .padding(CardDetailsPanelDimens.spacingXs),
                            style = typography.caption,
                            color = colors.textPrimary,
                        )
                    } else {
                        fun save() {
                            val parsed = parseDeadline(draft)
                            if (parsed == null) { invalid = true; return }
                            invalid = false; submitted = parsed; pending = true; onDeadline(parsed)
                        }
                        DeadlinePickerButton(
                            value = draft,
                            onValueChange = { draft = it; invalid = false; pending = false },
                            enabled = !card.deadlineSaving,
                            modifier = Modifier.focusRequester(deadlineFocus).onPreviewKeyEvent { event ->
                                if (event.key == Key.Escape && event.type == KeyEventType.KeyDown && !card.deadlineSaving) { editing = false; focus.requestFocus(); true } else false
                            },
                        )
                        if (invalid) Text("Выберите дату в календаре.", style = typography.caption, color = colors.danger)
                        if (card.deadlineError && pending) Text("Не удалось сохранить дату. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
                        Row(horizontalArrangement = Arrangement.spacedBy(CardDetailsPanelDimens.spacingM)) {
                            Text("Сохранить", Modifier.clickable(enabled = !card.deadlineSaving, onClick = ::save).padding(CardDetailsPanelDimens.spacingXs), style = typography.caption, color = colors.textPrimary)
                            if (card.deadline != null) Text(
                                text = "Снять дату",
                                modifier = Modifier.clickable(enabled = !card.deadlineSaving) {
                                    invalid = false; submitted = null; pending = true; onDeadline(null)
                                }.padding(CardDetailsPanelDimens.spacingXs),
                                style = typography.caption,
                                color = colors.textPrimary,
                            )
                            Text("Отмена", Modifier.clickable(enabled = !card.deadlineSaving) { editing = false; pending = false }.padding(CardDetailsPanelDimens.spacingXs), style = typography.caption, color = colors.textMuted)
                        }
                    }
                }
            }
        },
    )
    if (confirmDelete) {
        Dialog(
            onDismissRequest = { if (!card.deleting) { confirmDelete = false; focus.requestFocus() } },
            properties = DialogProperties(dismissOnBackPress = !card.deleting, dismissOnClickOutside = !card.deleting),
            content = {
            BoardDeleteConfirmation(
                title = "Удалить карточку?",
                description = "Карточка «${card.title}» исчезнет с доски.",
                error = "Не удалось удалить карточку. Попробуйте ещё раз.".takeIf { attemptedDelete && card.deleteError && !card.deleting },
                deleting = card.deleting,
                onCancel = { confirmDelete = false; focus.requestFocus() },
                onConfirm = { attemptedDelete = true; onChecklistIntent(BoardIntent.DeleteCard(card.id)) },
                confirmDescription = "Подтвердить удаление карточки",
            )
        },
        )
    }
}

fun displayDeadline(iso: String): String = parseIsoCardDeadline(iso)?.let(::formatCardDeadlineInput) ?: iso

fun parseDeadline(text: String): String? = parseCardDeadlineInput(text)?.toIsoString()

@Composable
@Preview(name = "Карточка с деталями", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_CardPreview() {
    AssisterPreview(padding = 0.dp) {
        CardDetailsPanel(previewCardDetails, {}, {}, {}, {}, {}, modifier = Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Выполненная", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_DonePreview() {
    AssisterPreview(padding = 0.dp) {
        CardDetailsPanel(previewCardDetails.copy(isDone = true), {}, {}, {}, {}, {}, modifier = Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Просроченная", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_OverduePreview() {
    AssisterPreview(padding = 0.dp) {
        CardDetailsPanel(previewCardDetails.copy(isOverdue = true), {}, {}, {}, {}, {}, modifier = Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Редактирование дедлайна", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_DeadlinePreview() {
    AssisterPreview(padding = 0.dp) {
        CardDetailsPanel(previewCardDetails, {}, {}, {}, {}, {}, autoEditDeadline = true, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun CardDetailsPanelStatePreview(card: CardDetailsItem, undoNotice: UndoNoticeItem? = null) {
    AssisterPreview(padding = 0.dp) { CardDetailsPanel(card, {}, {}, {}, {}, {}, undoNotice = undoNotice, modifier = Modifier.fillMaxSize()) }
}

@Composable
@Preview(name = "Сохранение", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_SavingPreview() = CardDetailsPanelStatePreview(previewCardDetails.copy(titleSaving = true, descriptionSaving = true, statusSaving = true, deadlineSaving = true))

@Composable
@Preview(name = "Ошибки сохранения", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_ErrorsPreview() = CardDetailsPanelStatePreview(previewCardDetails.copy(titleError = true, descriptionError = true, statusError = true, deadlineError = true))

@Composable
@Preview(name = "Удаление", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_DeletingPreview() = CardDetailsPanelStatePreview(previewCardDetails.copy(deleting = true))

@Composable
@Preview(name = "Ошибка удаления", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_DeleteErrorPreview() = CardDetailsPanelStatePreview(previewCardDetails.copy(deleteError = true))

@Composable
@Preview(name = "Без дедлайна", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_NoDeadlinePreview() = CardDetailsPanelStatePreview(previewCardDetails.copy(deadline = null))

@Composable
@Preview(name = "Отмена действия", widthDp = 360, heightDp = 800)
private fun CardDetailsPanel_UndoPreview() = CardDetailsPanelStatePreview(previewCardDetails, UndoNoticeItem(1, "Пункт чек-листа удалён"))
