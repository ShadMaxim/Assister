package app.assister.inbox.ui.desktop

import app.assister.inbox.ui.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.components.DeadlinePickerButton
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.InboxIntent
import app.assister.inbox.api.InboxTriageItem
import app.assister.inbox.ui.preview.previewInboxTriage

private object InboxTriageDeadlineDimens {
    val spacingColumnInset = AssisterSpacing.columnInset
    val spacingM = AssisterSpacing.m
    val spacingS = AssisterSpacing.s
}

@Composable
internal fun InboxTriageDeadline(
    triage: InboxTriageItem,
    onIntent: (InboxIntent) -> Unit,
    inputModifier: Modifier,
    onDone: () -> Unit,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(InboxTriageDeadlineDimens.spacingColumnInset)) {
        Row(horizontalArrangement = Arrangement.spacedBy(InboxTriageDeadlineDimens.spacingM), verticalAlignment = Alignment.CenterVertically) {
            Text("дедлайн", style = typography.caption, color = colors.textMuted)
            Text("D — задать", Modifier.clearAndSetSemantics {}, style = typography.meta, color = colors.textMuted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(InboxTriageDeadlineDimens.spacingS), verticalAlignment = Alignment.CenterVertically) {
            AssisterTextField(
                value = triage.deadline,
                onValueChange = { onIntent(InboxIntent.EditDeadline(it)) },
                placeholder = "ДД.ММ.ГГГГ",
                onSubmit = onDone,
                modifier = inputModifier.weight(1f).semantics { contentDescription = "Дедлайн" },
                readOnly = triage.saving,
            )
            if (triage.deadline.isNotEmpty()) {
                Text(
                    "Снять",
                    Modifier.clickable(enabled = !triage.saving, role = Role.Button) { onIntent(InboxIntent.EditDeadline("")) }
                        .padding(InboxTriageDeadlineDimens.spacingS),
                    style = typography.caption,
                    color = colors.textMuted,
                )
            }
        }
        DeadlinePickerButton(triage.deadline, { onIntent(InboxIntent.EditDeadline(it)) }, enabled = !triage.saving)
        if (triage.deadlineInvalid) {
            Text("Укажите дату и, при необходимости, время: ДД.ММ.ГГГГ ЧЧ:ММ", style = typography.caption, color = colors.danger)
        }
    }
}

@Composable
@Preview(name = "Указанный дедлайн", widthDp = 355, heightDp = 110)
private fun InboxTriageDeadline_DatePreview() {
    AssisterPreview {
        InboxTriageDeadline(previewInboxTriage, {}, Modifier, {})
    }
}

@Composable
@Preview(name = "Неверная дата", widthDp = 355, heightDp = 110)
private fun InboxTriageDeadline_InvalidPreview() {
    AssisterPreview {
        InboxTriageDeadline(previewInboxTriage.copy(deadline = "31.02.2026", deadlineInvalid = true), {}, Modifier, {})
    }
}

@Composable
@Preview(name = "Пустой дедлайн", widthDp = 355, heightDp = 110)
private fun InboxTriageDeadline_EmptyPreview() {
    AssisterPreview { InboxTriageDeadline(previewInboxTriage.copy(deadline = ""), {}, Modifier, {}) }
}

@Composable
@Preview(name = "Сохранение", widthDp = 355, heightDp = 110)
private fun InboxTriageDeadline_SavingPreview() {
    AssisterPreview { InboxTriageDeadline(previewInboxTriage.copy(saving = true), {}, Modifier, {}) }
}
