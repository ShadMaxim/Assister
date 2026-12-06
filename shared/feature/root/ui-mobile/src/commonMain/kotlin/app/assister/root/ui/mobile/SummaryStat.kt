package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun SummaryStat(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Column(modifier.background(AssisterTheme.colors.surfaceRaised, AssisterTheme.shapes.card).border(AssisterSizes.Stroke.hairline, AssisterTheme.colors.borderDefault, AssisterTheme.shapes.card).padding(AssisterSpacing.s)) {
        Text(value, style = AssisterTheme.typography.number, color = color)
        Text(label, style = AssisterTheme.typography.caption, color = AssisterTheme.colors.textSecondary)
    }
}

@Composable
@Preview(name = "Итоги недели", widthDp = 412)
private fun SummaryStat_Preview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) {
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            SummaryStat("3", "в архив", AssisterTheme.colors.accent, Modifier.weight(1f))
            SummaryStat("2", "перенесено", AssisterTheme.colors.warning, Modifier.weight(1f))
            SummaryStat("1", "из плана", AssisterTheme.colors.textPrimary, Modifier.weight(1f))
        }
    }
}
