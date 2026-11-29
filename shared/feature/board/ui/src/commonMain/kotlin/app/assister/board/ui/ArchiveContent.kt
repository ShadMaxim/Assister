package app.assister.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.ArchiveComponent
import app.assister.board.api.ArchiveUiState
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

@Composable
fun ArchiveContent(component: ArchiveComponent, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    ArchiveScreen(state, component::restore, onBack, modifier, component::requestDelete, component::cancelDelete, component::confirmDelete)
}

@Composable
internal fun ArchiveScreen(
    state: ArchiveUiState,
    onRestore: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestDelete: (String) -> Unit = {},
    onCancelDelete: () -> Unit = {},
    onConfirmDelete: () -> Unit = {},
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(modifier.background(colors.bgBase).padding(AssisterSpacing.xl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xl)) {
        Text("Архив проектов", style = typography.screenTitle, color = colors.textPrimary)
        if (state.error) Text("Не удалось восстановить проект. Попробуйте ещё раз.", style = typography.body, color = colors.danger)
        when (val projects = state.projects) {
            null -> Text("Загрузка…", style = typography.body, color = colors.textMuted)
            else -> if (projects.isEmpty()) {
                Text("В архиве пока нет проектов", style = typography.body, color = colors.textMuted)
                Text("Вернуться к доске", modifier = Modifier.clickable(onClick = onBack), style = typography.bodyStrong, color = colors.accent)
            } else {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
                    projects.forEach { project ->
                        Row(Modifier.fillMaxWidth().background(colors.surfaceRaised, AssisterTheme.shapes.card)
                            .border(AssisterSizes.Stroke.hairline, colors.borderDefault, AssisterTheme.shapes.card)
                            .padding(AssisterSpacing.l), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(project.name, style = typography.bodyStrong, color = colors.textPrimary)
                                Text("В архиве с ${project.archivedDate}", style = typography.meta, color = colors.textMuted)
                            }
                            Text("Восстановить", modifier = Modifier.clickable(enabled = project.id !in state.restoringIds) { onRestore(project.id) }
                                .padding(AssisterSpacing.s), style = typography.bodyStrong,
                                color = if (project.id in state.restoringIds) colors.textMuted else colors.accent)
                            Text("Удалить", modifier = Modifier.clickable(enabled = project.id !in state.restoringIds) { onRequestDelete(project.id) }
                                .padding(AssisterSpacing.s), style = typography.bodyStrong, color = colors.danger)
                        }
                    }
                }
            }
        }
    }
    state.deleteTarget?.let { project ->
        Dialog(onDismissRequest = { if (!state.deleting) onCancelDelete() },
            properties = DialogProperties(dismissOnBackPress = !state.deleting, dismissOnClickOutside = !state.deleting)) {
            Column(Modifier.width(AssisterSizes.Desktop.cardPanel).background(colors.surfaceRaised, AssisterTheme.shapes.dialog)
                .border(AssisterSizes.Stroke.hairline, colors.borderStrong, AssisterTheme.shapes.dialog)
                .padding(AssisterSpacing.xxl), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xl)) {
                Text("Удалить проект?", style = typography.screenTitle, color = colors.textPrimary)
                Text("Проект «${project.name}», его колонки и карточки будут удалены, в том числе карточки из архива недель.",
                    style = typography.body, color = colors.textSecondary)
                if (state.deleteError) Text("Не удалось удалить проект. Возможно, он уже восстановлен. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    Text("Отмена", Modifier.clickable(enabled = !state.deleting, onClick = onCancelDelete).padding(AssisterSpacing.s),
                        style = typography.body, color = colors.textPrimary)
                    Spacer(Modifier.width(AssisterSpacing.s))
                    Text("Удалить", Modifier.background(colors.danger, AssisterTheme.shapes.control)
                        .clickable(enabled = !state.deleting, onClick = onConfirmDelete).padding(AssisterSpacing.s),
                        style = typography.bodyStrong, color = colors.onAccent)
                }
            }
        }
    }
}
