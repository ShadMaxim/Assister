package app.assister.quickadd.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.assister.core.ui.theme.AssisterTheme
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview

@Composable
internal fun MicButton() {
    val colors = AssisterTheme.colors
    val iconColor = colors.textMuted
    Box(
        modifier = Modifier.size(QuickAddScreenDimens.mic).border(QuickAddScreenDimens.hairline, colors.borderStrong, AssisterTheme.shapes.control)
            .semantics { contentDescription = "Надиктовать — скоро" },
        contentAlignment = Alignment.Center,
        content = {
            Canvas(Modifier.size(QuickAddScreenDimens.micIcon)) {
                val stroke = QuickAddScreenDimens.progressStroke.toPx()
                drawRoundRect(
                    color = iconColor,
                    topLeft = Offset(size.width * .35f, size.height * .1f),
                    size = Size(size.width * .3f, size.height * .5f),
                    cornerRadius = CornerRadius(size.width * .15f),
                    style = Stroke(stroke),
                )
                drawArc(
                    color = iconColor,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(size.width * .16f, size.height * .31f),
                    size = Size(size.width * .68f, size.height * .5f),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
                drawLine(iconColor, Offset(size.width * .5f, size.height * .81f), Offset(size.width * .5f, size.height * .98f), stroke, StrokeCap.Round)
            }
        },
    )
}

@Composable
@Preview(name = "Диктовка недоступна")
private fun MicButton_Preview() {
    AssisterPreview { MicButton() }
}
