package app.assister.voice.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.voice.api.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun VoiceButton(label: String, primary: Boolean, onClick: () -> Unit) {
    val colors = AssisterTheme.colors
    val shape = AssisterTheme.shapes.control
    Text(label, Modifier.clip(shape).background(if (primary) colors.accent else colors.surfaceRaised).border(AssisterSizes.Stroke.hairline, colors.borderStrong, shape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.s), color = if (primary) colors.onAccent else colors.textPrimary, style = AssisterTheme.typography.bodyStrong)
}

@Composable
@Preview(name = "Основная и обычная")
private fun VoiceButton_Preview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) {
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.s)) {
            VoiceButton("Отмена", primary = false) {}
            VoiceButton("Начать", primary = true) {}
        }
    }
}
