package app.assister.voice.ui.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterTheme
import app.assister.voice.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview

@Composable
internal fun VoiceMicrophone() {
    val colors = AssisterTheme.colors
    Box(Modifier.size(AssisterSizes.Desktop.statusBar).background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(AssisterSizes.Desktop.toastIcon)) {
            val stroke = AssisterSizes.Stroke.progress.toPx()
            drawRoundRect(
                color = colors.onAccent,
                topLeft = Offset(size.width * .35f, size.height * .1f),
                size = Size(size.width * .3f, size.height * .5f),
                cornerRadius = CornerRadius(size.width * .15f),
                style = Stroke(stroke),
            )
            drawArc(colors.onAccent, 0f, 180f, false, Offset(size.width * .16f, size.height * .31f), Size(size.width * .68f, size.height * .5f), style = Stroke(stroke, cap = StrokeCap.Round))
            drawLine(colors.onAccent, Offset(size.width * .5f, size.height * .81f), Offset(size.width * .5f, size.height * .98f), stroke, StrokeCap.Round)
        }
    }
}

@Composable
@Preview(name = "Микрофон")
private fun VoiceMicrophone_Preview() {
    AssisterPreview { VoiceMicrophone() }
}
