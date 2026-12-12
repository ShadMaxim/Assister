package app.assister.quickadd.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.quickadd.api.QuickAddChip
import app.assister.quickadd.api.QuickAddIntent
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.quickadd.ui.preview.previewQuickAddChips

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickAddChips(chips: List<QuickAddChip>, enabled: Boolean, onIntent: (QuickAddIntent) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(QuickAddChipsDimens.spacingS),
        verticalArrangement = Arrangement.spacedBy(QuickAddChipsDimens.spacingS),
        content = {
            chips.forEach { chip -> QuickAddChipButton(chip, enabled) { onIntent(QuickAddIntent.ToggleChip(chip.kind)) } }
        },
    )
}

@Composable
@Preview(name = "Доступны", widthDp = 600)
private fun QuickAddChips_EnabledPreview() {
    AssisterPreview { QuickAddChips(previewQuickAddChips, enabled = true, onIntent = {}) }
}

@Composable
@Preview(name = "Заблокированы", widthDp = 600)
private fun QuickAddChips_DisabledPreview() {
    AssisterPreview { QuickAddChips(previewQuickAddChips, enabled = false, onIntent = {}) }
}
