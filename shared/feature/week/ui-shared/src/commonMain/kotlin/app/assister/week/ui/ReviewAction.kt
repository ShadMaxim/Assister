package app.assister.week.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterSpacing

@Composable
internal fun ReviewAction(label: String, enabled: Boolean, compact: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    Text(
        text = label,
        modifier = modifier.height(if (compact) AssisterSizes.Android.touchTarget else FridayReviewDimens.buttonHeight)
            .background(if (enabled) colors.surfaceRaised else colors.controlOff, AssisterTheme.shapes.control)
            .border(FridayReviewDimens.hairline, colors.borderDefault, AssisterTheme.shapes.control)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = FridayReviewDimens.spacingS, vertical = FridayReviewDimens.spacingXs),
        style = AssisterTheme.typography.caption,
        color = if (enabled) colors.textPrimary else colors.textMuted,
        maxLines = 1,
    )
}

@Composable
@Preview(name = "Доступна и недоступна")
private fun ReviewAction_Preview() {
    AssisterPreview {
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            ReviewAction("Разделить", enabled = true, compact = false) {}
            ReviewAction("Оставлено", enabled = false, compact = false) {}
        }
    }
}

@Composable
@Preview(name = "На телефоне")
private fun ReviewAction_CompactPreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) {
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            ReviewAction("Разделить", enabled = true, compact = true) {}
            ReviewAction("Оставлено", enabled = false, compact = true) {}
        }
    }
}
