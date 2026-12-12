package app.assister.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.assister.board.api.ArchiveUiState
import app.assister.board.ui.preview.previewArchive
import app.assister.board.ui.preview.previewArchivedProject
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

private object ArchiveScreenDimens {
    val spacingXl = AssisterSpacing.xl
    val spacingS = AssisterSpacing.s
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingL = AssisterSpacing.l
}

@Composable
fun ArchiveScreen(
    state: ArchiveUiState,
    onRestore: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestDelete: (String) -> Unit = {},
    onCancelDelete: () -> Unit = {},
    onConfirmDelete: () -> Unit = {},
    selectedProjectId: String? = null,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(modifier.background(colors.bgBase).padding(ArchiveScreenDimens.spacingXl), verticalArrangement = Arrangement.spacedBy(ArchiveScreenDimens.spacingXl)) {
        Text("Архив проектов", style = typography.screenTitle, color = colors.textPrimary)
        if (state.error) Text("Не удалось восстановить проект. Попробуйте ещё раз.", style = typography.body, color = colors.danger)
        when (val projects = state.projects) {
            null -> Text("Загрузка…", style = typography.body, color = colors.textMuted)
            else -> if (projects.isEmpty()) {
                Text("В архиве пока нет проектов", style = typography.body, color = colors.textMuted)
                Text("Вернуться к доске", modifier = Modifier.clickable(onClick = onBack), style = typography.bodyStrong, color = colors.accent)
            } else {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(ArchiveScreenDimens.spacingS)) {
                    projects.forEach { project ->
                        key(project.id) {
                            val selected = project.id == selectedProjectId
                            val bringIntoView = remember { BringIntoViewRequester() }
                            LaunchedEffect(selected) {
                                if (selected) bringIntoView.bringIntoView()
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().bringIntoViewRequester(bringIntoView).semantics { this.selected = selected }
                                    .background(if (selected) colors.surfaceSelected else colors.surfaceRaised, AssisterTheme.shapes.card)
                                    .border(ArchiveScreenDimens.hairlineStroke, if (selected) colors.accent else colors.borderDefault, AssisterTheme.shapes.card)
                                    .padding(ArchiveScreenDimens.spacingL),
                                verticalAlignment = Alignment.CenterVertically,
                                content = {
                                Column(Modifier.weight(1f)) {
                                    Text(project.name, style = typography.bodyStrong, color = colors.textPrimary)
                                    Text("В архиве с ${project.archivedDate}", style = typography.meta, color = colors.textMuted)
                                }
                                Text(
                                    text = "Восстановить",
                                    modifier = Modifier.clickable(enabled = project.id !in state.restoringIds) { onRestore(project.id) }
                                        .padding(ArchiveScreenDimens.spacingS),
                                    style = typography.bodyStrong,
                                    color = if (project.id in state.restoringIds) colors.textMuted else colors.accent,
                                )
                                Text(
                                    text = "Удалить",
                                    modifier = Modifier.clickable(enabled = project.id !in state.restoringIds) { onRequestDelete(project.id) }
                                        .padding(ArchiveScreenDimens.spacingS),
                                    style = typography.bodyStrong,
                                    color = colors.danger,
                                )
                            },
                            )
                        }
                    }
                }
            }
        }
    }
    state.deleteTarget?.let { project ->
        Dialog(
            onDismissRequest = { if (!state.deleting) onCancelDelete() },
            properties = DialogProperties(dismissOnBackPress = !state.deleting, dismissOnClickOutside = !state.deleting),
            content = {
            BoardDeleteConfirmation(
                title = "Удалить проект?",
                description = "Проект «${project.name}», его колонки и карточки будут удалены, в том числе карточки из архива недель.",
                error = "Не удалось удалить проект. Возможно, он уже восстановлен. Попробуйте ещё раз.".takeIf { state.deleteError },
                deleting = state.deleting,
                onCancel = onCancelDelete,
                onConfirm = onConfirmDelete,
            )
        },
        )
    }
}

@Composable
@Preview(name = "Архив проектов", widthDp = 690, heightDp = 440)
private fun ArchiveScreen_ProjectsPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveScreen(previewArchive, {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Пустой архив", widthDp = 690, heightDp = 440)
private fun ArchiveScreen_EmptyPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveScreen(ArchiveUiState(projects = emptyList()), {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Загрузка", widthDp = 690, heightDp = 440)
private fun ArchiveScreen_LoadingPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveScreen(ArchiveUiState(), {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Ошибка восстановления", widthDp = 690, heightDp = 440)
private fun ArchiveScreen_FailurePreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveScreen(previewArchive.copy(error = true), {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Выбранный архивный проект", widthDp = 690, heightDp = 440)
private fun ArchiveScreen_SelectedPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveScreen(previewArchive, {}, {}, Modifier.fillMaxSize(), selectedProjectId = previewArchivedProject.id)
    }
}

@Composable
@Preview(name = "Восстановление", widthDp = 690, heightDp = 440)
private fun ArchiveScreen_RestoringPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveScreen(previewArchive.copy(restoringIds = setOf(previewArchivedProject.id)), {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Подтверждение удаления", widthDp = 690, heightDp = 440)
private fun ArchiveScreen_DeleteConfirmPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveScreen(previewArchive.copy(deleteTarget = previewArchivedProject), {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Удаление", widthDp = 690, heightDp = 440)
private fun ArchiveScreen_DeletingPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveScreen(previewArchive.copy(deleteTarget = previewArchivedProject, deleting = true), {}, {}, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Ошибка удаления", widthDp = 690, heightDp = 440)
private fun ArchiveScreen_DeleteErrorPreview() {
    AssisterPreview(padding = 0.dp) {
        ArchiveScreen(previewArchive.copy(deleteTarget = previewArchivedProject, deleteError = true), {}, {}, Modifier.fillMaxSize())
    }
}
