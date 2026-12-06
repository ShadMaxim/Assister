package app.assister.weekarchive.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun ArchiveTag(text: String, background: androidx.compose.ui.graphics.Color, color: androidx.compose.ui.graphics.Color) {
    Text(text, Modifier.background(background, AssisterTheme.shapes.tag).padding(horizontal = AssisterSpacing.s, vertical = AssisterSpacing.xs), style = AssisterTheme.typography.meta, color = color)
}

@Composable
@Preview(name = "Метки недели")
private fun ArchiveTag_Preview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) {
        val colors = AssisterTheme.colors
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.xs)) {
            ArchiveTag("закрыто 3", colors.accent.copy(alpha = .14f), colors.accent)
            ArchiveTag("перенесено 2", colors.warning.copy(alpha = .14f), colors.warning)
            ArchiveTag("из плана 1", colors.surfaceRaised, colors.textSecondary)
        }
    }
}
