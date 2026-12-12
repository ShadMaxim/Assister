package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.BoardIntent
import app.assister.board.api.ColumnItem
import app.assister.board.ui.preview.previewBoardColumn
import app.assister.board.ui.preview.previewCustomColumn
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object ColumnHeaderDimens {
    val projectInputHeight = AssisterSizes.Desktop.projectInputHeight
    val navItem = AssisterSizes.Desktop.navItem
    val spacingColumnInset = AssisterSpacing.columnInset
    val spacingXs = AssisterSpacing.xs
}

@Composable
internal fun ColumnHeader(column: ColumnItem, onIntent: (BoardIntent) -> Unit, renaming: Boolean, renameFailed: Boolean,
    deleting: Boolean, deleteFailed: Boolean, moving: Boolean, moveFailed: Boolean, canMoveLeft: Boolean, canMoveRight: Boolean,
    onMove: (Int) -> Unit, onDragStart: (Offset) -> Unit, onDragUpdate: (Offset) -> Unit, onDragEnd: () -> Unit, onDragCancel: () -> Unit, initialNameDraft: String? = null) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var attemptedDelete by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(initialNameDraft != null) }
    var submitted by rememberSaveable { mutableStateOf(initialNameDraft != null && renameFailed) }
    var title by rememberSaveable { mutableStateOf(initialNameDraft ?: column.title) }
    var requestFocus by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val currentDragStart by rememberUpdatedState(onDragStart)
    val currentDragUpdate by rememberUpdatedState(onDragUpdate)
    val currentDragEnd by rememberUpdatedState(onDragEnd)
    val currentDragCancel by rememberUpdatedState(onDragCancel)
    var titleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dragPoint by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(column.title, submitted) {
        if (editing && submitted && title.trim() == column.title) { editing = false; submitted = false }
    }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().height(if (editing) ColumnHeaderDimens.projectInputHeight else ColumnHeaderDimens.navItem)
                .padding(horizontal = ColumnHeaderDimens.spacingColumnInset),
            verticalAlignment = Alignment.CenterVertically,
            content = {
                if (editing) {
                    AssisterTextField(
                        value = title,
                        onValueChange = { title = it; submitted = false },
                        placeholder = "Название колонки",
                        onSubmit = {
                            val trimmed = title.trim()
                            when {
                                trimmed.isEmpty() || renaming -> Unit
                                trimmed == column.title -> { editing = false; submitted = false }
                                else -> { submitted = true; onIntent(BoardIntent.RenameColumn(column.id, trimmed)) }
                            }
                        },
                        modifier = Modifier.weight(1f).focusRequester(focusRequester).onPreviewKeyEvent { event ->
                            if (!renaming && event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                                editing = false; submitted = false; true
                            } else false
                        },
                    )
                    LaunchedEffect(requestFocus) { if (requestFocus) { focusRequester.requestFocus(); requestFocus = false } }
                } else {
                    Text(
                        text = column.title.uppercase(),
                        style = typography.columnTitle,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f).onGloballyPositioned { titleCoordinates = it }
                            .then(if (column.isCustom && !moving && !deleting && !renaming) Modifier.pointerInput(column.id) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        titleCoordinates?.let { coordinates -> dragPoint = coordinates.localToRoot(offset); currentDragStart(dragPoint) }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        titleCoordinates?.let { coordinates -> dragPoint = coordinates.localToRoot(change.position); currentDragUpdate(dragPoint) }
                                    },
                                    onDragEnd = { currentDragEnd() },
                                    onDragCancel = { currentDragCancel() },
                                )
                            } else Modifier),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(column.counter, style = typography.meta, color = colors.textMuted, modifier = Modifier.padding(start = ColumnHeaderDimens.spacingXs))
                Box {
                    Box(
                        modifier = Modifier.width(ColumnHeaderDimens.navItem).height(ColumnHeaderDimens.navItem)
                            .semantics { contentDescription = "Действия колонки ${column.title}" }
                            .clickable(enabled = !editing && !renaming && !deleting && !moving) { menuExpanded = true },
                        contentAlignment = Alignment.Center,
                        content = {
                        Text("⋮", style = typography.body, color = colors.textMuted)
                    },
                    )
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = colors.surfaceRaised) {
                        ColumnActionsMenu(
                            isCustom = column.isCustom,
                            canMoveLeft = canMoveLeft,
                            canMoveRight = canMoveRight,
                            onRename = { menuExpanded = false; title = column.title; submitted = false; editing = true; requestFocus = true },
                            onMove = { menuExpanded = false; onMove(it) },
                            onDelete = { menuExpanded = false; attemptedDelete = false; confirmDelete = true },
                        )
                    }
                }
            },
        )
        if (moveFailed && !moving) Text(
            text = "Не удалось переместить колонку. Попробуйте ещё раз.",
            style = typography.caption,
            color = colors.danger,
            modifier = Modifier.padding(horizontal = ColumnHeaderDimens.spacingColumnInset),
        )
        if (editing && submitted && renameFailed && !renaming) {
            Text(
                text = "Не удалось переименовать. Попробуйте ещё раз.",
                style = typography.caption,
                color = colors.danger,
                modifier = Modifier.padding(horizontal = ColumnHeaderDimens.spacingColumnInset),
            )
        }
    }
    if (confirmDelete) {
        Dialog(
            onDismissRequest = { if (!deleting) confirmDelete = false },
            properties = DialogProperties(dismissOnBackPress = !deleting, dismissOnClickOutside = !deleting),
            content = {
            BoardDeleteConfirmation(
                title = "Удалить колонку?",
                description = "Карточки из колонки «${column.title}» будут перенесены в «Позже».",
                error = "Не удалось удалить колонку. Проверьте, доступна ли колонка «Позже», и попробуйте ещё раз."
                    .takeIf { attemptedDelete && deleteFailed && !deleting },
                deleting = deleting,
                onCancel = { confirmDelete = false },
                onConfirm = { attemptedDelete = true; onIntent(BoardIntent.DeleteColumn(column.id)) },
            )
        },
        )
    }
}

@Composable
@Preview(name = "Прогресс недели", widthDp = 300, heightDp = 180)
private fun ColumnHeader_CurrentPreview() {
    AssisterPreview {
        ColumnHeader(
            column = previewBoardColumn,
            onIntent = {},
            renaming = false,
            renameFailed = false,
            deleting = false,
            deleteFailed = false,
            moving = false,
            moveFailed = false,
            canMoveLeft = true,
            canMoveRight = false,
            onMove = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Редактирование", widthDp = 300, heightDp = 180)
private fun ColumnHeader_EditingPreview() {
    AssisterPreview {
        ColumnHeader(
            column = previewCustomColumn,
            onIntent = {},
            renaming = false,
            renameFailed = false,
            deleting = false,
            deleteFailed = false,
            moving = false,
            moveFailed = false,
            canMoveLeft = true,
            canMoveRight = false,
            onMove = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
            initialNameDraft = "На согласовании",
        )
    }
}

@Composable
@Preview(name = "Ошибка переименования", widthDp = 300, heightDp = 180)
private fun ColumnHeader_FailedPreview() {
    AssisterPreview {
        ColumnHeader(
            column = previewCustomColumn,
            onIntent = {},
            renaming = false,
            renameFailed = true,
            deleting = false,
            deleteFailed = false,
            moving = false,
            moveFailed = false,
            canMoveLeft = true,
            canMoveRight = false,
            onMove = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
            initialNameDraft = "На согласовании",
        )
    }
}

@Composable
private fun ColumnHeaderStatePreview(
    column: ColumnItem = previewCustomColumn, deleting: Boolean = false, deleteFailed: Boolean = false,
    moving: Boolean = false, moveFailed: Boolean = false, renaming: Boolean = false,
) {
    AssisterPreview {
        ColumnHeader(
            column = column,
            onIntent = {},
            renaming = renaming,
            renameFailed = false,
            deleting = deleting,
            deleteFailed = deleteFailed,
            moving = moving,
            moveFailed = moveFailed,
            canMoveLeft = true,
            canMoveRight = true,
            onMove = {},
            onDragStart = {},
            onDragUpdate = {},
            onDragEnd = {},
            onDragCancel = {},
        )
    }
}

@Composable
@Preview(name = "Пользовательская колонка", widthDp = 300, heightDp = 180)
private fun ColumnHeader_CustomPreview() = ColumnHeaderStatePreview()

@Composable
@Preview(name = "Сохранение имени", widthDp = 300, heightDp = 180)
private fun ColumnHeader_RenamingPreview() = ColumnHeaderStatePreview(renaming = true)

@Composable
@Preview(name = "Удаление", widthDp = 300, heightDp = 180)
private fun ColumnHeader_DeletingPreview() = ColumnHeaderStatePreview(deleting = true)

@Composable
@Preview(name = "Ошибка удаления", widthDp = 300, heightDp = 180)
private fun ColumnHeader_DeleteFailedPreview() = ColumnHeaderStatePreview(deleteFailed = true)

@Composable
@Preview(name = "Перемещение", widthDp = 300, heightDp = 180)
private fun ColumnHeader_MovingPreview() = ColumnHeaderStatePreview(moving = true)

@Composable
@Preview(name = "Ошибка перемещения", widthDp = 300, heightDp = 180)
private fun ColumnHeader_MoveFailedPreview() = ColumnHeaderStatePreview(moveFailed = true)
