package app.assister.quickadd.ui.mobile

import app.assister.quickadd.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.quickadd.ui.preview.previewQuickAddProjectChip

@Composable
internal fun QuickAddChip(chip: QuickAddChip, enabled: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    Row(
        modifier = Modifier.heightIn(min = AssisterSizes.Android.touchTarget).background(colors.bgBase, AssisterTheme.shapes.chip)
            .border(AssisterSizes.Stroke.hairline, if (chip.expanded) colors.accent else colors.borderStrong, AssisterTheme.shapes.chip)
            .semantics { contentDescription = "${chip.key}: ${chip.value}" }
            .clickable(enabled = enabled && chip.enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = AssisterSpacing.toast),
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        content = {
        Text(chip.key, style = AssisterTheme.typography.meta, color = colors.textSecondary, maxLines = 1)
        Text(chip.value, style = AssisterTheme.typography.caption, color = if (chip.enabled) colors.textPrimary else colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    },
    )
}

@Composable
@Preview(name = "Обычный")
private fun QuickAddChip_DefaultPreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) { QuickAddChip(previewQuickAddProjectChip, enabled = true) {} }
}

@Composable
@Preview(name = "Развёрнут")
private fun QuickAddChip_ExpandedPreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) { QuickAddChip(previewQuickAddProjectChip.copy(expanded = true), enabled = true) {} }
}

@Composable
@Preview(name = "Недоступен")
private fun QuickAddChip_DisabledPreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) { QuickAddChip(previewQuickAddProjectChip.copy(value = "—", enabled = false), enabled = true) {} }
}
