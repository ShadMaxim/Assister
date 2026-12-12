package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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

private object InboxColumnChoicesDimens {
    val spacingColumnInset = AssisterSpacing.columnInset
}

@Composable
internal fun InboxColumnChoices(triage: InboxTriageItem, onIntent: (InboxIntent) -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(InboxColumnChoicesDimens.spacingColumnInset)) {
        Text("КОЛОНКА", style = typography.label, color = colors.textMuted)
        triage.columns.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InboxColumnChoicesDimens.spacingColumnInset)) {
                row.forEach { column ->
                    InboxColumnChoice(column, enabled = !triage.saving, Modifier.weight(1f)) {
                        onIntent(InboxIntent.ChooseColumn(column.id))
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (triage.columns.isEmpty() && !triage.destinationsFailed) {
            Text(
                text = if (triage.destinationsLoading) "Загрузка колонок…" else "Нет доступных колонок",
                style = typography.caption,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
@Preview(name = "Колонки", widthDp = 355, heightDp = 170)
private fun InboxColumnChoices_SelectedPreview() {
    AssisterPreview {
        InboxColumnChoices(previewInboxTriage, {})
    }
}

@Composable
@Preview(name = "Проект не выбран", widthDp = 355, heightDp = 170)
private fun InboxColumnChoices_NoProjectPreview() {
    AssisterPreview {
        InboxColumnChoices(previewInboxTriage.copy(projectSelected = false, columns = persistentListOf()), {})
    }
}

@Composable
@Preview(name = "Сохранение", widthDp = 355, heightDp = 170)
private fun InboxColumnChoices_SavingPreview() {
    AssisterPreview { InboxColumnChoices(previewInboxTriage.copy(saving = true), {}) }
}
