package app.assister.quickadd.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.components.AssisterTextField
import app.assister.core.ui.components.DeadlinePickerButton
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.QuickAddChip
import app.assister.quickadd.api.QuickAddChipKind
import app.assister.quickadd.api.QuickAddIntent
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.quickadd.ui.preview.previewQuickAddColumnChip
import app.assister.quickadd.ui.preview.previewQuickAddDeadlineChip
import app.assister.quickadd.ui.preview.previewQuickAddProjectChip

/** Список вариантов развёрнутого чипа проекта или колонки либо поле даты. */
@Composable
fun QuickAddChipEditor(chip: QuickAddChip, onIntent: (QuickAddIntent) -> Unit, onDeadlineFocus: (Boolean) -> Unit, modifier: Modifier = Modifier) {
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
            DeadlinePickerButton(chip.draft.orEmpty(), { onIntent(QuickAddIntent.EditDeadline(it)) })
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

@Composable
@Preview(name = "Проекты", widthDp = 600)
private fun QuickAddChipEditor_ProjectPreview() {
    AssisterPreview { QuickAddChipEditor(previewQuickAddProjectChip, {}, {}) }
}

@Composable
@Preview(name = "Колонки", widthDp = 600)
private fun QuickAddChipEditor_ColumnPreview() {
    AssisterPreview { QuickAddChipEditor(previewQuickAddColumnChip, {}, {}) }
}

@Composable
@Preview(name = "Дедлайн", widthDp = 600)
private fun QuickAddChipEditor_DeadlinePreview() {
    AssisterPreview { QuickAddChipEditor(previewQuickAddDeadlineChip, {}, {}) }
}
