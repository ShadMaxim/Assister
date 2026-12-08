package app.assister.quickadd.ui.mobile

import app.assister.quickadd.ui.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.components.DeadlinePickerButton
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.quickadd.ui.preview.previewQuickAddColumnChip
import app.assister.quickadd.ui.preview.previewQuickAddDeadlineChip
import app.assister.quickadd.ui.preview.previewQuickAddProjectChip

@Composable
internal fun QuickAddChipEditor(chip: QuickAddChip, onIntent: (QuickAddIntent) -> Unit) {
    val colors = AssisterTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
        if (chip.kind == QuickAddChipKind.Deadline) {
            val focus = remember { FocusRequester() }
            DeadlinePickerButton(chip.draft.orEmpty(), { onIntent(QuickAddIntent.EditDeadline(it)) })
            AssisterTextField(chip.draft.orEmpty(), { onIntent(QuickAddIntent.EditDeadline(it)) }, "пятница, 5 декабря, 04.12",
                { onIntent(QuickAddIntent.ToggleChip(QuickAddChipKind.Deadline)) },
                Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Дедлайн" })
        } else {
            chip.options.forEach { option ->
                Text((if (option.selected) "✓ " else "   ") + option.label,
                    Modifier.fillMaxWidth().heightIn(min = AssisterSizes.Android.touchTarget).clickable(role = Role.Button) {
                        onIntent(if (chip.kind == QuickAddChipKind.Project) QuickAddIntent.ChooseProject(option.id) else QuickAddIntent.ChooseColumn(option.id.orEmpty()))
                    }.wrapContentHeight(Alignment.CenterVertically), style = AssisterTheme.typography.body,
                    color = if (option.selected) colors.accentText else colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
@Preview(name = "Проекты", widthDp = 412)
private fun QuickAddChipEditor_ProjectPreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) { QuickAddChipEditor(previewQuickAddProjectChip) {} }
}

@Composable
@Preview(name = "Колонки", widthDp = 412)
private fun QuickAddChipEditor_ColumnPreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) { QuickAddChipEditor(previewQuickAddColumnChip) {} }
}

@Composable
@Preview(name = "Дедлайн", widthDp = 412)
private fun QuickAddChipEditor_DeadlinePreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) { QuickAddChipEditor(previewQuickAddDeadlineChip) {} }
}
