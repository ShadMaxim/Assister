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
        Modifier.width(NewProjectDialogContentDimens.projectDialogWidth)
            .height(NewProjectDialogContentDimens.projectDialogHeight)
            .background(colors.surfaceRaised, AssisterTheme.shapes.dialog)
            .border(
                NewProjectDialogContentDimens.hairlineStroke,
                colors.borderStrong,
                AssisterTheme.shapes.dialog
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
    ) {
        Text("Новый проект", style = t.screenTitle, color = colors.textPrimary)
        Column(verticalArrangement = Arrangement.spacedBy(NewProjectDialogContentDimens.spacingXs)) {
            Text("НАЗВАНИЕ", style = t.label, color = colors.textMuted)
            AssisterTextField(
                name, { name = it }, "Название проекта", submit,
                Modifier.fillMaxWidth().height(NewProjectDialogContentDimens.projectInputHeight)
                    .focusRequester(focus)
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
                                NewProjectDialogContentDimens.progressStroke,
                                colors.textPrimary,
                                shape
                            ) else Modifier
                        )
                        .semantics { contentDescription = names[index] }
                        .selectable(
                            choice == color,
                            enabled = !state.isCreatingProject,
                            role = Role.RadioButton
                        ) { color = choice },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.size(NewProjectDialogContentDimens.spacingXl)
                                .background(colors.projects.all[index], AssisterTheme.shapes.tag)
                        )
                    }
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
                        Modifier.weight(1f).background(colors.bgBase, shape).border(
                            NewProjectDialogContentDimens.hairlineStroke,
                            colors.borderDefault,
                            shape
                        ).padding(NewProjectDialogContentDimens.spacingS)
                    ) {
                        Text(title, style = t.bodyStrong, color = colors.textPrimary, maxLines = 1)
                        Text(dates, style = t.meta, color = colors.textMuted)
                    }
                }
            }
            Text(
                "Системные колонки можно переименовать — их роль при закрытии недели сохранится. Свои колонки добавляются на доске.",
                style = t.caption,
                color = colors.textMuted
            )
        }
        Row(
            Modifier.fillMaxWidth()
                .toggleable(pinned, enabled = !state.isCreatingProject, role = Role.Switch) {
                    pinned = it
                }, verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Закрепить в боковой панели",
                Modifier.weight(1f),
                style = t.body,
                color = colors.textPrimary
            )
            Box(
                Modifier.width(NewProjectDialogContentDimens.projectSwitchWidth)
                    .height(NewProjectDialogContentDimens.projectSwitchHeight)
                    .background(if (pinned) colors.accent else colors.controlOff, CircleShape)
                    .padding(NewProjectDialogContentDimens.progressStroke)
            ) {
                Box(
                    Modifier.size(NewProjectDialogContentDimens.projectSwitchThumb)
                        .align(if (pinned) Alignment.CenterEnd else Alignment.CenterStart)
                        .background(colors.textSecondary, CircleShape)
                )
            }
        }
        if (state.projectCreationError) Text(
            "Не удалось создать проект. Попробуйте ещё раз.",
            style = t.caption,
            color = colors.danger
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(
                Modifier.height(NewProjectDialogContentDimens.projectButtonHeight).border(
                NewProjectDialogContentDimens.hairlineStroke,
                colors.borderStrong,
                shape
            )
                .clickable(enabled = !state.isCreatingProject) { onIntent(BoardIntent.CloseProjectDialog) }
                .padding(horizontal = NewProjectDialogContentDimens.spacingL),
                contentAlignment = Alignment.Center
            ) {
                Text("Отмена", style = t.body, color = colors.textPrimary)
            }
            Spacer(Modifier.width(NewProjectDialogContentDimens.spacingS))
            Box(
                Modifier.height(NewProjectDialogContentDimens.projectButtonHeight).background(
                    if (name.isNotBlank() && !state.isCreatingProject) colors.accent else colors.controlOff,
                    shape
                )
                    .clickable(
                        enabled = name.isNotBlank() && !state.isCreatingProject,
                        onClick = submit
                    ).padding(horizontal = NewProjectDialogContentDimens.spacingL),
                contentAlignment = Alignment.Center
            ) {
                Text("Создать ↵", style = t.bodyStrong, color = colors.onAccent)
            }
        }
    }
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
            previewRootBoard.copy(projectCreationError = true),
            {},
            initialName = "Мой проект"
        )
    }
}

@Composable
@Preview(name = "Создание", widthDp = 550, heightDp = 510)
private fun NewProjectDialogContent_CreatingPreview() {
    AssisterPreview(padding = 0.dp) {
        NewProjectDialogContent(
            previewRootBoard.copy(
                isCreatingProject = true
            ), {}, initialName = "Мой проект"
        )
    }
}
