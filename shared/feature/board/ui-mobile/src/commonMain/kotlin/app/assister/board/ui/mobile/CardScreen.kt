package app.assister.board.ui.mobile

import app.assister.board.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.BoardIntent
import app.assister.board.api.CardDetailsItem
import app.assister.board.api.UndoNoticeItem
import app.assister.core.ui.components.AssisterCheckbox
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.components.AssisterUndoNotice
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun CardScreen(
    card: CardDetailsItem,
    onIntent: (BoardIntent) -> Unit,
    modifier: Modifier = Modifier,
    undoNotice: UndoNoticeItem? = null,
    onCommentVoice: ((String, (String) -> Unit) -> Unit)? = null
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    var menu by rememberSaveable(card.id) { mutableStateOf(false) }
    var confirmDelete by rememberSaveable(card.id) { mutableStateOf(false) }
    var attemptedDelete by rememberSaveable(card.id) { mutableStateOf(false) }
    var deadlineEditing by rememberSaveable(card.id) { mutableStateOf(false) }
    var deadlineDraft by rememberSaveable(card.id) { mutableStateOf("") }
    var deadlinePending by rememberSaveable(card.id) { mutableStateOf(false) }
    var deadlineSubmitted by rememberSaveable(card.id) { mutableStateOf<String?>(null) }
    var deadlineInvalid by rememberSaveable(card.id) { mutableStateOf(false) }
    var comment by rememberSaveable(card.id) { mutableStateOf("") }
    var commentVersion by rememberSaveable(card.id) { mutableStateOf<Int?>(null) }
    LaunchedEffect(card.deadline, card.deadlineSaving, card.deadlineError, deadlinePending) {
        if (deadlinePending && !card.deadlineSaving && !card.deadlineError && card.deadline == deadlineSubmitted) {
            deadlinePending = false; deadlineEditing = false
        }
    }
    LaunchedEffect(card.commentVersion, commentVersion) {
        if (commentVersion != null && card.commentVersion > commentVersion!!) {
            comment = ""; commentVersion = null
        }
    }
    fun sendComment() {
        if (!card.commentAdding && comment.isNotBlank()) {
            commentVersion = card.commentVersion
            onIntent(BoardIntent.AddCardComment(card.id, comment.trim()))
        }
    }

    fun saveDeadline() {
        val parsed = parseDeadline(deadlineDraft)
        if (parsed == null) {
            deadlineInvalid = true; return
        }
        deadlineInvalid = false; deadlineSubmitted = parsed; deadlinePending = true
        onIntent(BoardIntent.SetCardDeadline(card.id, parsed))
    }
    Column(modifier.fillMaxSize().imePadding().background(colors.bgBase)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(AssisterSizes.Android.touchTarget)
                    .semantics { contentDescription = "Назад к доске" }
                    .clickable(
                        enabled = !card.titleSaving && !card.descriptionSaving,
                        role = Role.Button
                    ) { onIntent(BoardIntent.CloseCard) }, contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "‹",
                    style = typography.screenTitle,
                    color = colors.textPrimary,
                )
            }
            Text(
                "${card.projectName} / ${card.columnName}".uppercase(),
                Modifier.weight(1f),
                style = typography.meta,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box {
                Box(
                    Modifier.size(AssisterSizes.Android.touchTarget)
                        .semantics { contentDescription = "Действия карточки" }
                        .clickable(role = Role.Button) { menu = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "⋮",
                        style = typography.screenTitle,
                        color = colors.textPrimary,
                    )
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    containerColor = colors.surfaceRaised
                ) {
                    DropdownMenuItem(
                        text = { Text("Удалить карточку", color = colors.danger) },
                        enabled = !card.deleting,
                        onClick = { menu = false; attemptedDelete = false; confirmDelete = true })
                }
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(AssisterSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xl)
        ) {
            CardEditableField(
                card.id,
                "заголовок",
                card.title,
                false,
                card.titleSaving,
                card.titleError,
                { onIntent(BoardIntent.SetCardTitle(card.id, it)) },
                {})
            Row(
                Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget)
                    .background(colors.surfaceRaised, AssisterTheme.shapes.control).border(
                        AssisterSizes.Stroke.hairline,
                        colors.borderDefault,
                        AssisterTheme.shapes.control
                    )
                    .clickable(enabled = !card.statusSaving, role = Role.Button) {
                        onIntent(
                            BoardIntent.SetCardDone(card.id, !card.isDone)
                        )
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssisterCheckbox(
                    card.isDone,
                    { onIntent(BoardIntent.SetCardDone(card.id, it)) },
                    enabled = !card.statusSaving
                )
                Spacer(Modifier.width(AssisterSpacing.s))
                Text(
                    if (card.isDone) "Вернуть в работу" else "Отметить выполненной",
                    style = typography.bodyStrong,
                    color = colors.textPrimary
                )
            }
            if (card.statusError) Text(
                "Не удалось изменить статус. Попробуйте ещё раз.",
                style = typography.caption,
                color = colors.danger
            )
            Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                Text(
                    text = "дедлайн · ${card.deadline?.let(::displayDeadline) ?: "не задан"}",
                    style = typography.body,
                    color = if (card.isOverdue) colors.danger else colors.textSecondary
                )
                Text(
                    text = "колонка · ${card.columnName}",
                    style = typography.body,
                    color = colors.textSecondary
                )
                if (!deadlineEditing) {
                    Text(
                        "Изменить дату",
                        Modifier.clickable(role = Role.Button) {
                            deadlineDraft =
                                card.deadline?.let(::displayDeadline) ?: ""; deadlineInvalid =
                            false; deadlineEditing = true
                        }.padding(AssisterSpacing.xs),
                        style = typography.caption,
                        color = colors.textPrimary
                    )
                } else {
                    AssisterTextField(
                        deadlineDraft,
                        { deadlineDraft = it; deadlineInvalid = false; deadlinePending = false },
                        "ДД.ММ.ГГГГ",
                        ::saveDeadline,
                        Modifier.fillMaxWidth()
                    )
                    if (deadlineInvalid) Text(
                        "Введите дату в формате ДД.ММ.ГГГГ.",
                        style = typography.caption,
                        color = colors.danger
                    )
                    if (card.deadlineError && deadlinePending) Text(
                        "Не удалось сохранить дату. Попробуйте ещё раз.",
                        style = typography.caption,
                        color = colors.danger
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
                        Text(
                            "Сохранить",
                            Modifier.clickable(
                                enabled = !card.deadlineSaving,
                                role = Role.Button,
                                onClick = ::saveDeadline
                            ).padding(AssisterSpacing.xs),
                            style = typography.caption,
                            color = colors.textPrimary
                        )
                        if (card.deadline != null) Text(
                            "Снять дату",
                            Modifier.clickable(
                                enabled = !card.deadlineSaving,
                                role = Role.Button
                            ) {
                                deadlineSubmitted = null
                                deadlinePending = true
                                onIntent(BoardIntent.SetCardDeadline(card.id, null))
                            }.padding(AssisterSpacing.xs),
                            style = typography.caption,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Отмена",
                            modifier = Modifier
                                .clickable(
                                    enabled = !card.deadlineSaving,
                                    role = Role.Button
                                ) { deadlineEditing = false; deadlinePending = false }
                                .padding(AssisterSpacing.xs),
                            style = typography.caption,
                            color = colors.textSecondary)
                    }
                }
            }
            LabelSection(card, onIntent, {})
            CardEditableField(
                card.id,
                "описание",
                card.description,
                true,
                card.descriptionSaving,
                card.descriptionError,
                { onIntent(BoardIntent.SetCardDescription(card.id, it)) },
                {})
            ChecklistSection(card, onIntent, {})
            CardLinksSection(card, onIntent, {})
            Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                Text(
                    text = "ЖУРНАЛ",
                    style = typography.meta,
                    color = colors.textSecondary,
                )
                card.timeline.forEach { item ->
                    key(item.id) {
                        Column {
                            Text(
                                "${item.source} · ${item.date}",
                                style = typography.meta,
                                color = colors.textSecondary
                            )
                            Text(
                                item.text,
                                style = if (item.isComment) typography.body else typography.caption,
                                color = if (item.isComment) colors.textPrimary else colors.textSecondary
                            )
                        }
                    }
                }
            }
        }
        undoNotice?.let { notice ->
            AssisterUndoNotice(
                notice.message,
                { onIntent(BoardIntent.Undo(notice.id)) },
                Modifier.fillMaxWidth().padding(horizontal = AssisterSpacing.m),
                notice.destination,
                notice.busy,
                notice.error
            )
        }
        Column(Modifier.fillMaxWidth().background(colors.bgBase).padding(AssisterSpacing.m)) {
            if (card.commentError && commentVersion != null) Text(
                "Не удалось отправить комментарий. Попробуйте ещё раз.",
                style = typography.caption,
                color = colors.danger
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)
            ) {
                AssisterTextField(
                    comment,
                    {
                        if (!card.commentAdding) {
                            comment = it; commentVersion = null
                        }
                    },
                    "Комментарий",
                    ::sendComment,
                    Modifier.weight(1f).semantics { contentDescription = "Новый комментарий" },
                    readOnly = card.commentAdding
                )
                if (onCommentVoice != null) Box(
                    Modifier.size(AssisterSizes.Android.touchTarget)
                        .semantics { contentDescription = "Надиктовать комментарий" }
                        .clickable(enabled = !card.commentAdding, role = Role.Button) {
                            onCommentVoice(
                                comment
                            ) { text -> comment = text; commentVersion = null }
                        }, contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "●",
                        style = typography.bodyStrong,
                        color = colors.accent,
                    )
                }
                Box(
                    Modifier.size(AssisterSizes.Android.touchTarget)
                        .semantics { contentDescription = "Отправить комментарий" }
                        .clickable(
                            enabled = !card.commentAdding && comment.isNotBlank(),
                            role = Role.Button,
                            onClick = ::sendComment
                        ), contentAlignment = Alignment.Center) {
                    Text(
                        text = "➤",
                        style = typography.bodyStrong,
                        color = colors.accent,
                    )
                }
            }
        }
    }
    if (confirmDelete) Dialog(
        onDismissRequest = { if (!card.deleting) confirmDelete = false },
        properties = DialogProperties(
            dismissOnBackPress = !card.deleting,
            dismissOnClickOutside = !card.deleting
        )
    ) {
        BoardDeleteConfirmation(
            "Удалить карточку?",
            "Карточка «${card.title}» исчезнет с доски.",
            "Не удалось удалить карточку. Попробуйте ещё раз.".takeIf { attemptedDelete && card.deleteError && !card.deleting },
            card.deleting,
            onCancel = { confirmDelete = false },
            onConfirm = { attemptedDelete = true; onIntent(BoardIntent.DeleteCard(card.id)) },
            confirmDescription = "Подтвердить удаление карточки"
        )
    }
}

@Composable
private fun CardScreenPreview(card: CardDetailsItem, undoNotice: UndoNoticeItem? = null) {
    AssisterMobilePreview {
        CardScreen(
            card,
            {},
            Modifier.fillMaxSize(),
            undoNotice,
            onCommentVoice = { _, _ -> })
    }
}

@Composable
@Preview(name = "Карточка", widthDp = 412, heightDp = 915)
private fun CardScreen_ContentPreview() = CardScreenPreview(previewCardDetails)

@Composable
@Preview(name = "Выполненная, просроченная", widthDp = 412, heightDp = 915)
private fun CardScreen_DonePreview() =
    CardScreenPreview(previewCardDetails.copy(isDone = true, isOverdue = true))

@Composable
@Preview(name = "Без дедлайна и описания", widthDp = 412, heightDp = 915)
private fun CardScreen_EmptyPreview() = CardScreenPreview(
    previewCardDetails.copy(
        deadline = null,
        description = "",
        checklist = kotlinx.collections.immutable.persistentListOf(),
        links = kotlinx.collections.immutable.persistentListOf(),
        timeline = kotlinx.collections.immutable.persistentListOf()
    )
)

@Composable
@Preview(name = "Сохранение", widthDp = 412, heightDp = 915)
private fun CardScreen_SavingPreview() = CardScreenPreview(
    previewCardDetails.copy(
        titleSaving = true,
        descriptionSaving = true,
        statusSaving = true,
        commentAdding = true,
        labelsBusy = true
    )
)

@Composable
@Preview(name = "Ошибки", widthDp = 412, heightDp = 915)
private fun CardScreen_ErrorsPreview() = CardScreenPreview(
    previewCardDetails.copy(
        titleError = true,
        descriptionError = true,
        statusError = true,
        labelsError = true,
        checklistAddError = true,
        linkAddError = true
    )
)

@Composable
@Preview(name = "Отмена действия", widthDp = 412, heightDp = 915)
private fun CardScreen_UndoPreview() =
    CardScreenPreview(previewCardDetails, UndoNoticeItem(1, "Пункт удалён", busy = true))
