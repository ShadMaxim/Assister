package app.assister.voice.ui.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterTheme
import app.assister.voice.api.*
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview

@Composable
internal fun VoiceWave() {
    val color = AssisterTheme.colors.accent
    val line = AssisterSizes.Stroke.progress
    Canvas(Modifier.fillMaxWidth().height(AssisterSizes.Desktop.voiceWaveHeight)) {
        val heights = listOf(.25f,.42f,.7f,.5f,.85f,.55f,.34f,.72f,.9f,.5f,.38f,.68f,.84f,.46f,.3f,.6f,.8f,.95f,.56f,.38f,.63f,.75f,.42f,.25f)
        val step = size.width / (heights.size * 2)
        repeat(heights.size * 2) { i ->
            val height = size.height * heights[i % heights.size]
            val x = step * (i + .5f)
            drawLine(color, Offset(x, (size.height-height)/2), Offset(x, (size.height+height)/2), line.toPx())
        }
    }
}

@Composable
@Preview(name = "Волна записи", widthDp = 600)
private fun VoiceWave_Preview() {
    AssisterPreview { VoiceWave() }
}
