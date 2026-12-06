package app.assister.voice.ui.mobile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.voice.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview

@Composable
internal fun VoiceMic(recording: Boolean) {
    val colors = AssisterTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(AssisterSizes.Android.micButton).background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(AssisterSizes.Android.micButton / 2)) { drawCircle(colors.onAccent, style = androidx.compose.ui.graphics.drawscope.Stroke(AssisterSizes.Stroke.progress.toPx())) }
        }
        if (recording) Canvas(Modifier.weight(1f).height(AssisterSizes.Desktop.voiceWaveHeight)) {
            repeat(18) { index ->
                val x = size.width * (index + 0.5f) / 18f
                val h = size.height * (0.25f + (index % 5) * 0.14f)
                drawLine(colors.accent, androidx.compose.ui.geometry.Offset(x, (size.height - h) / 2), androidx.compose.ui.geometry.Offset(x, (size.height + h) / 2), AssisterSizes.Stroke.progress.toPx())
            }
        }
    }
}

@Composable
@Preview(name = "Запись", widthDp = 412)
private fun VoiceMic_RecordingPreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) { VoiceMic(recording = true) }
}

@Composable
@Preview(name = "Ожидание", widthDp = 412)
private fun VoiceMic_IdlePreview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) { VoiceMic(recording = false) }
}
