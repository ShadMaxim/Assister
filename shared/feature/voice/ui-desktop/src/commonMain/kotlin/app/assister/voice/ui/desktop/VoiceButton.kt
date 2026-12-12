package app.assister.voice.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.Role
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.voice.api.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview

@Composable
internal fun VoiceButton(label: String, primary: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.control
    Row(
        modifier = Modifier.height(AssisterSizes.Desktop.projectButtonHeight).clip(shape).background(if (primary) colors.accent else colors.surfaceRaised)
            .border(AssisterSizes.Stroke.hairline, if (primary) colors.accent else colors.borderStrong, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = AssisterSpacing.l),
        verticalAlignment = Alignment.CenterVertically,
        content = {
        Text(label, style = AssisterTheme.typography.body, color = if (primary) colors.onAccent else colors.textPrimary)
    },
    )
}

@Composable
@Preview(name = "Основная и обычная")
private fun VoiceButton_Preview() {
    AssisterPreview(padding = AssisterSpacing.m) {
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            VoiceButton("Отмена", primary = false) {}
            VoiceButton("Начать", primary = true) {}
        }
    }
}
