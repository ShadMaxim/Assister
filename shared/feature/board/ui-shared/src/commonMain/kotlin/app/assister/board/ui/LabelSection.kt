package app.assister.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.board.api.BoardIntent
import app.assister.board.api.CardDetailsItem
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import kotlinx.collections.immutable.persistentListOf

private object LabelSectionDimens {
    val spacingS = AssisterSpacing.s
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingXs = AssisterSpacing.xs
    val spacingM = AssisterSpacing.m
}

@Composable
fun LabelSection(card: CardDetailsItem, onIntent: (BoardIntent) -> Unit, returnFocus: () -> Unit) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    var expanded by rememberSaveable(card.id) { mutableStateOf(false) }
    var creating by rememberSaveable(card.id) { mutableStateOf(false) }
    var draft by rememberSaveable(card.id) { mutableStateOf("") }
    var submittedVersion by rememberSaveable(card.id) { mutableStateOf<Int?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(creating) { if (creating && !card.labelsBusy) focus.requestFocus() }
    LaunchedEffect(card.labelsVersion, submittedVersion) {
        val previous = submittedVersion
        if (previous != null && card.labelsVersion > previous) { draft = ""; submittedVersion = null; creating = false }
    }
    Column(verticalArrangement = Arrangement.spacedBy(LabelSectionDimens.spacingS)) {
        Text("метки", style = typography.caption, color = colors.textMuted)
        card.labels.filter { it.assigned }.forEach { label ->
            Text(
                text = "${label.name}  ×",
                modifier = Modifier.semantics { contentDescription = "Снять метку ${label.name}" }
                    .background(colors.surfaceMuted, AssisterTheme.shapes.item).border(LabelSectionDimens.hairlineStroke, colors.borderDefault, AssisterTheme.shapes.item)
                    .clickable(enabled = !card.labelsBusy, role = Role.Button) { submittedVersion = null; onIntent(BoardIntent.SetLabelAssigned(card.id, label.id, false)) }
                    .padding(horizontal = LabelSectionDimens.spacingS, vertical = LabelSectionDimens.spacingXs),
                style = typography.caption,
                color = colors.textPrimary,
            )
        }
        Text(
            text = if (expanded) "Скрыть метки" else "+ метка",
            modifier = Modifier.clickable(role = Role.Button) { expanded = !expanded }
                .padding(LabelSectionDimens.spacingXs),
            style = typography.caption,
            color = colors.textMuted,
        )
        if (expanded) {
            card.labels.filterNot { it.assigned }.forEach { label ->
                Text(
                    text = "+ ${label.name}",
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Назначить метку ${label.name}" }
                        .clickable(enabled = !card.labelsBusy, role = Role.Button) { submittedVersion = null; onIntent(BoardIntent.SetLabelAssigned(card.id, label.id, true)) }
                        .padding(LabelSectionDimens.spacingXs),
                    style = typography.body,
                    color = colors.textPrimary,
                )
            }
            if (creating) {
                fun save() { if (!card.labelsBusy && draft.isNotBlank()) { submittedVersion = card.labelsVersion; onIntent(BoardIntent.CreateAndAssignLabel(card.id, draft.trim())) } }
                AssisterTextField(
                    value = draft,
                    onValueChange = { if (!card.labelsBusy) { draft = it; submittedVersion = null } },
                    placeholder = "Название метки",
                    onSubmit = ::save,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Название новой метки" }.onPreviewKeyEvent { event ->
                        if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                            if (!card.labelsBusy) { creating = false; draft = ""; submittedVersion = null; returnFocus() }; true
                        } else false
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(LabelSectionDimens.spacingM)) {
                    Text("Добавить", Modifier.semantics { contentDescription = "Сохранить новую метку" }.clickable(enabled = !card.labelsBusy, role = Role.Button, onClick = ::save).padding(LabelSectionDimens.spacingXs), style = typography.caption, color = colors.textPrimary)
                    Text("Отмена", Modifier.clickable(enabled = !card.labelsBusy, role = Role.Button) { creating = false; draft = ""; submittedVersion = null; returnFocus() }.padding(LabelSectionDimens.spacingXs), style = typography.caption, color = colors.textMuted)
                }
            } else {
                Text("Создать метку", Modifier.clickable(enabled = !card.labelsBusy, role = Role.Button) { creating = true }.padding(LabelSectionDimens.spacingXs), style = typography.caption, color = colors.textPrimary)
            }
        }
        if (card.labelsError) Text("Не удалось изменить метки. Попробуйте ещё раз.", style = typography.caption, color = colors.danger)
    }
}

@Composable
@Preview(name = "Выбранная метка", widthDp = 355)
private fun LabelSection_LabelsPreview() {
    AssisterPreview {
        LabelSection(previewCardDetails, {}, {})
    }
}

@Composable
@Preview(name = "Без меток", widthDp = 355)
private fun LabelSection_EmptyPreview() {
    AssisterPreview {
        LabelSection(previewCardDetails.copy(labels = persistentListOf()), {}, {})
    }
}

@Composable
@Preview(name = "Ошибка", widthDp = 355)
private fun LabelSection_ErrorPreview() {
    AssisterPreview {
        LabelSection(previewCardDetails.copy(labelsError = true), {}, {})
    }
}

@Composable
@Preview(name = "Сохраняется", widthDp = 355)
private fun LabelSection_BusyPreview() {
    AssisterPreview { LabelSection(previewCardDetails.copy(labelsBusy = true), {}, {}) }
}
