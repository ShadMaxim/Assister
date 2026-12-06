package app.assister.root.ui.mobile

import app.assister.root.ui.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import app.assister.core.ui.theme.AssisterSizes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterMobilePreview
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

@Composable
internal fun NavIcon(icon: Int, color: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.size(AssisterSizes.Desktop.quickAddBadge)) {
        val u = size.width / 24f
        val stroke = 2f * u
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, Offset(x1*u,y1*u), Offset(x2*u,y2*u), stroke, StrokeCap.Round)
        fun rect(x: Float, y: Float, w: Float, h: Float) = drawRect(color, Offset(x*u,y*u), Size(w*u,h*u), style = Stroke(stroke))
        when (icon) {
            0 -> { rect(3f,5f,18f,16f); line(3f,10f,21f,10f); line(8f,3f,8f,7f); line(16f,3f,16f,7f) }
            1 -> { rect(3f,3f,7f,7f); rect(14f,3f,7f,7f); rect(3f,14f,7f,7f); rect(14f,14f,7f,7f) }
            2 -> { line(3f,13f,6f,5f); line(6f,5f,18f,5f); line(18f,5f,21f,13f); line(3f,13f,3f,20f); line(3f,20f,21f,20f); line(21f,20f,21f,13f); line(3f,13f,8f,13f); line(8f,13f,9f,15f); line(9f,15f,15f,15f); line(15f,15f,16f,13f); line(16f,13f,21f,13f) }
            3 -> { rect(3f,4f,18f,4f); line(5f,8f,5f,20f); line(5f,20f,19f,20f); line(19f,20f,19f,8f); line(10f,12f,14f,12f) }
            else -> { drawRoundRect(color, Offset(9f*u,3f*u), Size(6f*u,11f*u), androidx.compose.ui.geometry.CornerRadius(3f*u), style = Stroke(stroke)); drawArc(color, 0f, 180f, false, Offset(5f*u,4f*u), Size(14f*u,14f*u), style = Stroke(stroke)); line(12f,18f,12f,21f) }
        }
    }
}

@Composable
@Preview(name = "Все иконки")
private fun NavIcon_Preview() {
    AssisterMobilePreview(padding = AssisterSpacing.m) {
        Row(horizontalArrangement = Arrangement.spacedBy(AssisterSpacing.m)) {
            (0..4).forEach { NavIcon(it, AssisterTheme.colors.textPrimary) }
        }
    }
}
