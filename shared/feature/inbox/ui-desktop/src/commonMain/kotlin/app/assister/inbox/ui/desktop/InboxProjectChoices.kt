package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxTriageItem
import app.assister.inbox.ui.preview.previewInboxTriage
import kotlinx.collections.immutable.persistentListOf

private object InboxProjectChoicesDimens {
    val spacingColumnInset = AssisterSpacing.columnInset
    val spacingXxs = AssisterSpacing.xxs
}

@Composable
internal fun InboxProjectChoices(triage: InboxTriageItem, onIntent: (InboxIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(InboxProjectChoicesDimens.spacingColumnInset)) {
        Text("ПРОЕКТ", style = typography.label, color = colors.textMuted)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(InboxProjectChoicesDimens.spacingXxs)) {
            triage.projects.forEachIndexed { index, project ->
                InboxProjectChoice(project, number = (index + 1).takeIf { it <= 5 }, enabled = !triage.saving) {
                    onIntent(InboxIntent.ChooseProject(project.id))
                }
            }
        }
        if (triage.projects.isEmpty() && !triage.destinationsFailed) {
            Text(
                text = if (triage.destinationsLoading) "Загрузка проектов…" else "Нет активных проектов",
                style = typography.caption,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
@Preview(name = "Проекты", widthDp = 355, heightDp = 170)
private fun InboxProjectChoices_SelectedPreview() {
    AssisterPreview {
        InboxProjectChoices(previewInboxTriage, {})
    }
}

@Composable
@Preview(name = "Без проектов", widthDp = 355, heightDp = 170)
private fun InboxProjectChoices_EmptyPreview() {
    AssisterPreview {
        InboxProjectChoices(previewInboxTriage.copy(projects = persistentListOf(), projectSelected = false), {})
    }
}

@Composable
@Preview(name = "Сохранение", widthDp = 355, heightDp = 170)
private fun InboxProjectChoices_SavingPreview() {
    AssisterPreview { InboxProjectChoices(previewInboxTriage.copy(saving = true), {}) }
}
