package app.assister.quickadd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.QuickAddChip
import app.assister.quickadd.api.QuickAddChipKind
import app.assister.quickadd.api.QuickAddIntent

private object QuickAddChipsDimens {
    val chip = AssisterSizes.Desktop.quickAddChip
    val hairline = AssisterSizes.Stroke.hairline
    val spacingS = AssisterSpacing.s
    val spacingM = AssisterSpacing.m
    val spacingXs = AssisterSpacing.xs
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickAddChips(chips: List<QuickAddChip>, enabled: Boolean, onIntent: (QuickAddIntent) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(QuickAddChipsDimens.spacingS),
        verticalArrangement = Arrangement.spacedBy(QuickAddChipsDimens.spacingS),
    ) {
        chips.forEach { chip -> QuickAddChipButton(chip, enabled) { onIntent(QuickAddIntent.ToggleChip(chip.kind)) } }
    }
}

@Composable
private fun QuickAddChipButton(chip: QuickAddChip, enabled: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val active = chip.expanded
    Row(
        Modifier.height(QuickAddChipsDimens.chip)
            .background(colors.bgBase, AssisterTheme.shapes.card)
            .border(QuickAddChipsDimens.hairline, if (active) colors.accent else colors.borderStrong, AssisterTheme.shapes.card)
            .semantics { contentDescription = "${chip.key}: ${chip.value}" }
            .clickable(enabled = enabled && chip.enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = QuickAddChipsDimens.spacingM),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(QuickAddChipsDimens.spacingS),
    ) {
        Text(chip.key, style = AssisterTheme.typography.meta, color = colors.textSecondary, maxLines = 1)
        Text(
            chip.value, style = AssisterTheme.typography.caption,
            color = if (chip.enabled) colors.textPrimary else colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Список вариантов развёрнутого чипа проекта или колонки либо поле даты. */
@Composable
internal fun QuickAddChipEditor(chip: QuickAddChip, onIntent: (QuickAddIntent) -> Unit, onDeadlineFocus: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = AssisterTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(QuickAddChipsDimens.spacingXs)) {
        if (chip.kind == QuickAddChipKind.Deadline) {
            val focus = remember { FocusRequester() }
            AssisterTextField(
                chip.draft.orEmpty(), { onIntent(QuickAddIntent.EditDeadline(it)) }, "пятница, 5 декабря, 04.12",
                { onIntent(QuickAddIntent.ToggleChip(QuickAddChipKind.Deadline)) },
                Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { onDeadlineFocus(it.isFocused) }
                    .semantics { contentDescription = "Дедлайн" },
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        } else {
            chip.options.forEach { option ->
                Text(
                    (if (option.selected) "✓ " else "   ") + option.label,
                    Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        onIntent(
                            if (chip.kind == QuickAddChipKind.Project) QuickAddIntent.ChooseProject(option.id)
                            else QuickAddIntent.ChooseColumn(option.id.orEmpty()),
                        )
                    }.padding(vertical = QuickAddChipsDimens.spacingXs),
                    style = AssisterTheme.typography.body,
                    color = if (option.selected) colors.accentText else colors.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
