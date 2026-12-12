package app.assister.root.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.api.ProjectColor
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.preview.previewRootBoard

private object NewProjectDialogContentDimens {
    val projectDialogWidth = AssisterSizes.Desktop.projectDialogWidth
    val projectDialogHeight = AssisterSizes.Desktop.projectDialogHeight
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingXxl = AssisterSpacing.xxl
    val spacingXl = AssisterSpacing.xl
    val spacingXs = AssisterSpacing.xs
    val projectInputHeight = AssisterSizes.Desktop.projectInputHeight
    val spacingS = AssisterSpacing.s
    val navItem = AssisterSizes.Desktop.navItem
    val progressStroke = AssisterSizes.Stroke.progress
    val projectSwitchWidth = AssisterSizes.Desktop.projectSwitchWidth
    val projectSwitchHeight = AssisterSizes.Desktop.projectSwitchHeight
    val projectSwitchThumb = AssisterSizes.Desktop.projectSwitchThumb
    val projectButtonHeight = AssisterSizes.Desktop.projectButtonHeight
    val spacingL = AssisterSpacing.l
}

@Composable
fun NewProjectDialogContent(
    state: BoardUiState.Content,
    onIntent: (BoardIntent) -> Unit,
    initialName: String = "",
) {
    var name by remember { mutableStateOf(initialName) }
    var color by remember { mutableStateOf(ProjectColor.Green) }
    var pinned by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val colors = AssisterTheme.colors
    val t = AssisterTheme.typography
    val shape = AssisterTheme.shapes.control
    val submit = {
        if (name.isNotBlank() && !state.isCreatingProject) {
            onIntent(BoardIntent.CreateProject(name.trim(), color, pinned))
        }
    }
    Column(
        modifier = Modifier.width(NewProjectDialogContentDimens.projectDialogWidth)
            .height(NewProjectDialogContentDimens.projectDialogHeight)
            .background(colors.surfaceRaised, AssisterTheme.shapes.dialog)
            .border(
                width = NewProjectDialogContentDimens.hairlineStroke,
                color = colors.borderStrong,
                shape = AssisterTheme.shapes.dialog,
            )
            .padding(
                horizontal = NewProjectDialogContentDimens.spacingXxl,
                vertical = NewProjectDialogContentDimens.spacingXl
            )
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Enter && event.type == KeyEventType.KeyDown) {
                    submit();
                    true
                } else false
            },
        verticalArrangement = Arrangement.spacedBy(NewProjectDialogContentDimens.spacingXl),
        content = {
            Text("Новый проект", style = t.screenTitle, color = colors.textPrimary)
            Column(verticalArrangement = Arrangement.spacedBy(NewProjectDialogContentDimens.spacingXs)) {
                Text("НАЗВАНИЕ", style = t.label, color = colors.textMuted)
                AssisterTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "Название проекта",
                    onSubmit = submit,
                    modifier = Modifier.fillMaxWidth().height(NewProjectDialogContentDimens.projectInputHeight)
                        .focusRequester(focus),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(NewProjectDialogContentDimens.spacingXs)) {
                Text("ЦВЕТ", style = t.label, color = colors.textMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(NewProjectDialogContentDimens.spacingS)) {
                    val names =
                        listOf("Зелёный", "Синий", "Жёлтый", "Розовый", "Фиолетовый", "Бирюзовый")
                    ProjectColor.entries.forEachIndexed { index, choice ->
                        Box(
                            modifier = Modifier.size(NewProjectDialogContentDimens.navItem)
                            .then(
                                if (choice == color) Modifier.border(
                                    width = NewProjectDialogContentDimens.progressStroke,
                                    color = colors.textPrimary,
                                    shape = shape,
                                ) else Modifier
                            )
                            .semantics { contentDescription = names[index] }
                            .selectable(
                                selected = choice == color,
                                enabled = !state.isCreatingProject,
                                role = Role.RadioButton,
                                onClick = { color = choice },
                            ),
                            contentAlignment = Alignment.Center,
                            content = {
                                Box(
                                    Modifier.size(NewProjectDialogContentDimens.spacingXl)
                                        .background(colors.projects.all[index], AssisterTheme.shapes.tag)
                                )
                            },
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(NewProjectDialogContentDimens.spacingXs)) {
                Text("КОЛОНКИ ПО УМОЛЧАНИЮ", style = t.label, color = colors.textMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(NewProjectDialogContentDimens.spacingXs)) {
                    listOf(
                        "Текущая неделя" to state.currentWeekDates,
                        "Следующая неделя" to state.nextWeekDates,
                        "Позже" to "без даты"
                    ).forEach { (title, dates) ->
                        Column(
                            modifier = Modifier.weight(1f).background(colors.bgBase, shape).border(
                                width = NewProjectDialogContentDimens.hairlineStroke,
                                color = colors.borderDefault,
                                shape = shape,
                            ).padding(NewProjectDialogContentDimens.spacingS),
                            content = {
                                Text(title, style = t.bodyStrong, color = colors.textPrimary, maxLines = 1)
                                Text(dates, style = t.meta, color = colors.textMuted)
                            },
                        )
                    }
                }
                Text(
                    text = "Системные колонки можно переименовать — их роль при закрытии недели сохранится. Свои колонки добавляются на доске.",
                    style = t.caption,
                    color = colors.textMuted,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(pinned, enabled = !state.isCreatingProject, role = Role.Switch) {
                        pinned = it
                    },
                verticalAlignment = Alignment.CenterVertically,
                content = {
                    Text(
                        text = "Закрепить в боковой панели",
                        modifier = Modifier.weight(1f),
                        style = t.body,
                        color = colors.textPrimary,
                    )
                    Box(
                        modifier = Modifier.width(NewProjectDialogContentDimens.projectSwitchWidth)
                            .height(NewProjectDialogContentDimens.projectSwitchHeight)
                            .background(if (pinned) colors.accent else colors.controlOff, CircleShape)
                            .padding(NewProjectDialogContentDimens.progressStroke),
                        content = {
                            Box(
                                Modifier.size(NewProjectDialogContentDimens.projectSwitchThumb)
                                    .align(if (pinned) Alignment.CenterEnd else Alignment.CenterStart)
                                    .background(colors.textSecondary, CircleShape)
                            )
                        },
                    )
                },
            )
            if (state.projectCreationError) Text(
                text = "Не удалось создать проект. Попробуйте ещё раз.",
                style = t.caption,
                color = colors.danger,
            )
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    modifier = Modifier.height(NewProjectDialogContentDimens.projectButtonHeight).border(
                        width = NewProjectDialogContentDimens.hairlineStroke,
                        color = colors.borderStrong,
                        shape = shape,
                    )
                    .clickable(enabled = !state.isCreatingProject) { onIntent(BoardIntent.CloseProjectDialog) }
                    .padding(horizontal = NewProjectDialogContentDimens.spacingL),
                    contentAlignment = Alignment.Center,
                    content = {
                        Text("Отмена", style = t.body, color = colors.textPrimary)
                    },
                )
                Spacer(Modifier.width(NewProjectDialogContentDimens.spacingS))
                Box(
                    modifier = Modifier.height(NewProjectDialogContentDimens.projectButtonHeight).background(
                        color = if (name.isNotBlank() && !state.isCreatingProject) colors.accent else colors.controlOff,
                        shape = shape,
                    )
                        .clickable(
                            enabled = name.isNotBlank() && !state.isCreatingProject,
                            onClick = submit
                        ).padding(horizontal = NewProjectDialogContentDimens.spacingL),
                    contentAlignment = Alignment.Center,
                    content = {
                        Text("Создать ↵", style = t.bodyStrong, color = colors.onAccent)
                    },
                )
            }
        },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
@Preview(name = "Начальное состояние", widthDp = 550, heightDp = 510)
private fun NewProjectDialogContent_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        NewProjectDialogContent(previewRootBoard, {})
    }
}

@Composable
@Preview(name = "Введённое имя", widthDp = 550, heightDp = 510)
private fun NewProjectDialogContent_FilledPreview() {
    AssisterPreview(padding = 0.dp) {
        NewProjectDialogContent(previewRootBoard, {}, initialName = "Мой проект")
    }
}

@Composable
@Preview(name = "Ошибка создания", widthDp = 550, heightDp = 510)
private fun NewProjectDialogContent_ErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        NewProjectDialogContent(
            state = previewRootBoard.copy(projectCreationError = true),
            onIntent = {},
            initialName = "Мой проект",
        )
    }
}

@Composable
@Preview(name = "Создание", widthDp = 550, heightDp = 510)
private fun NewProjectDialogContent_CreatingPreview() {
    AssisterPreview(padding = 0.dp) {
        NewProjectDialogContent(
            state = previewRootBoard.copy(
                isCreatingProject = true
            ),
            onIntent = {},
            initialName = "Мой проект",
        )
    }
}
