package app.assister.quickadd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.QuickAddChip
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.quickadd.ui.preview.previewQuickAddProjectChip

@Composable
internal fun QuickAddChipButton(chip: QuickAddChip, enabled: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val active = chip.expanded
    Row(
        modifier = Modifier.height(QuickAddChipsDimens.chip)
            .background(colors.bgBase, AssisterTheme.shapes.card)
            .border(QuickAddChipsDimens.hairline, if (active) colors.accent else colors.borderStrong, AssisterTheme.shapes.card)
            .semantics { contentDescription = "${chip.key}: ${chip.value}" }
            .clickable(enabled = enabled && chip.enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = QuickAddChipsDimens.spacingM),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(QuickAddChipsDimens.spacingS),
        content = {
            Text(chip.key, style = AssisterTheme.typography.meta, color = colors.textSecondary, maxLines = 1)
            Text(
                text = chip.value,
                style = AssisterTheme.typography.caption,
                color = if (chip.enabled) colors.textPrimary else colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
@Preview(name = "Обычный")
private fun QuickAddChipButton_DefaultPreview() {
    AssisterPreview { QuickAddChipButton(previewQuickAddProjectChip, enabled = true) {} }
}

@Composable
@Preview(name = "Развёрнут")
private fun QuickAddChipButton_ExpandedPreview() {
    AssisterPreview { QuickAddChipButton(previewQuickAddProjectChip.copy(expanded = true), enabled = true) {} }
}

@Composable
@Preview(name = "Недоступен")
private fun QuickAddChipButton_DisabledPreview() {
    AssisterPreview { QuickAddChipButton(previewQuickAddProjectChip.copy(value = "—", enabled = false), enabled = true) {} }
}
