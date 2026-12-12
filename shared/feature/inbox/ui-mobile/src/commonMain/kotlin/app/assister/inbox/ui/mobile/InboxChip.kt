package app.assister.inbox.ui.mobile

import app.assister.inbox.ui.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.inbox.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun InboxChip(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit, dot: androidx.compose.ui.graphics.Color? = null) {
    val colors = AssisterTheme.colors
    Row(
        modifier = Modifier.heightIn(min = AssisterSizes.Android.touchTarget).background(if (selected) colors.chipSelected else colors.surfaceRaised, CircleShape)
            .border(AssisterSizes.Stroke.hairline, if (selected) colors.chipSelectedBorder else colors.borderStrong, CircleShape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick).padding(horizontal = AssisterSpacing.toast),
        horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.columnInset),
        verticalAlignment = Alignment.CenterVertically,
        content = {
        if (dot != null) Box(Modifier.size(AssisterSizes.Desktop.projectDot).background(dot, CircleShape))
        Text(text, style = AssisterTheme.typography.body, color = colors.textPrimary)
        if (selected) Text("✓", style = AssisterTheme.typography.body, color = colors.textSecondary)
    },
    )
}

@Composable
@Preview(name = "Чипы")
private fun InboxChipPreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) {
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            InboxChip("Android", selected = true, enabled = true, onClick = {}, dot = AssisterTheme.colors.projects.green)
            InboxChip("Дом", selected = false, enabled = true, onClick = {}, dot = AssisterTheme.colors.projects.blue)
            InboxChip("Текущая неделя", selected = false, enabled = true, onClick = {})
            InboxChip("Недоступно", selected = false, enabled = false, onClick = {})
        }
    }
}
