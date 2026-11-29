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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.api.ProjectColor
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

@Composable
internal fun NewProjectDialog(state: BoardUiState.Content, onIntent: (BoardIntent) -> Unit) {
    var name by remember { mutableStateOf("") }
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
    Dialog(
        onDismissRequest = { if (!state.isCreatingProject) onIntent(BoardIntent.CloseProjectDialog) },
        properties = DialogProperties(dismissOnBackPress = !state.isCreatingProject, dismissOnClickOutside = !state.isCreatingProject, usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.width(AssisterSizes.Desktop.projectDialogWidth).height(AssisterSizes.Desktop.projectDialogHeight)
                .background(colors.surfaceRaised, AssisterTheme.shapes.dialog)
                .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.dialog)
                .padding(horizontal = AssisterSpacing.xxl, vertical = AssisterSpacing.xl)
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Enter && event.type == KeyEventType.KeyDown) { submit(); true } else false
                },
            verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xl),
        ) {
            Text("Новый проект", style = t.screenTitle, color = colors.textPrimary)
            Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                Text("НАЗВАНИЕ", style = t.label, color = colors.textMuted)
                AssisterTextField(name, { name = it }, "Название проекта", submit,
                    Modifier.fillMaxWidth().height(AssisterSizes.Desktop.projectInputHeight).focusRequester(focus))
            }
            Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                Text("ЦВЕТ", style = t.label, color = colors.textMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    val names = listOf("Зелёный", "Синий", "Жёлтый", "Розовый", "Фиолетовый", "Бирюзовый")
                    ProjectColor.entries.forEachIndexed { index, choice ->
                        Box(Modifier.size(AssisterSizes.Desktop.navItem)
                            .then(if (choice == color) Modifier.border(AssisterSizes.Stroke.progress, colors.textPrimary, shape) else Modifier)
                            .semantics { contentDescription = names[index] }
                            .selectable(choice == color, enabled = !state.isCreatingProject, role = Role.RadioButton) { color = choice },
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.size(AssisterSpacing.xl).background(colors.projects.all[index], AssisterTheme.shapes.tag))
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                Text("КОЛОНКИ ПО УМОЛЧАНИЮ", style = t.label, color = colors.textMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
                    listOf("Текущая неделя" to state.currentWeekDates, "Следующая неделя" to state.nextWeekDates, "Позже" to "без даты").forEach { (title, dates) ->
                        Column(Modifier.weight(1f).background(colors.bgBase, shape).border(AssisterSizes.Stroke.hairline, colors.borderDefault, shape).padding(AssisterSpacing.s)) {
                            Text(title, style = t.bodyStrong, color = colors.textPrimary, maxLines = 1)
                            Text(dates, style = t.meta, color = colors.textMuted)
                        }
                    }
                }
                Text("Системные колонки можно переименовать — их роль при закрытии недели сохранится. Свои колонки добавляются на доске.", style = t.caption, color = colors.textMuted)
            }
            Row(Modifier.fillMaxWidth().toggleable(pinned, enabled = !state.isCreatingProject, role = Role.Switch) { pinned = it }, verticalAlignment = Alignment.CenterVertically) {
                Text("Закрепить в боковой панели", Modifier.weight(1f), style = t.body, color = colors.textPrimary)
                Box(Modifier.width(AssisterSizes.Desktop.projectSwitchWidth).height(AssisterSizes.Desktop.projectSwitchHeight).background(if (pinned) colors.accent else colors.controlOff, CircleShape).padding(AssisterSizes.Stroke.progress)) {
                    Box(Modifier.size(AssisterSizes.Desktop.projectSwitchThumb).align(if (pinned) Alignment.CenterEnd else Alignment.CenterStart).background(colors.textSecondary, CircleShape))
                }
            }
            if (state.projectCreationError) Text("Не удалось создать проект. Попробуйте ещё раз.", style = t.caption, color = colors.danger)
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(Modifier.height(AssisterSizes.Desktop.projectButtonHeight).border(AssisterSizes.Stroke.hairline, colors.borderStrong, shape)
                    .clickable(enabled = !state.isCreatingProject) { onIntent(BoardIntent.CloseProjectDialog) }.padding(horizontal = AssisterSpacing.l), contentAlignment = Alignment.Center) {
                    Text("Отмена", style = t.body, color = colors.textPrimary)
                }
                Spacer(Modifier.width(AssisterSpacing.s))
                Box(Modifier.height(AssisterSizes.Desktop.projectButtonHeight).background(if (name.isNotBlank() && !state.isCreatingProject) colors.accent else colors.controlOff, shape)
                    .clickable(enabled = name.isNotBlank() && !state.isCreatingProject, onClick = submit).padding(horizontal = AssisterSpacing.l), contentAlignment = Alignment.Center) {
                    Text("Создать ↵", style = t.bodyStrong, color = colors.onAccent)
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}
