package app.assister.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import app.assister.core.ui.theme.AssisterRadius
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterTheme

/**
 * Квадратный чекбокс из дизайна: пустая рамка `control.border` или заливка акцентом с галочкой.
 * На desktop размер [AssisterSizes.Desktop.checkbox]; на Android его кладут в цель касания 48.
 */
@Composable
fun AssisterCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = AssisterSizes.Desktop.checkbox,
    enabled: Boolean = true,
) {
    val colors = AssisterTheme.colors
    Canvas(
        modifier = modifier
            .size(size)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
    ) {
        val cornerRadius = CornerRadius(AssisterRadius.tag.toPx())
        if (checked) {
            drawRoundRect(color = colors.accent, cornerRadius = cornerRadius)
            val check = Path().apply {
                moveTo(this@Canvas.size.width * 0.24f, this@Canvas.size.height * 0.52f)
                lineTo(this@Canvas.size.width * 0.43f, this@Canvas.size.height * 0.71f)
                lineTo(this@Canvas.size.width * 0.77f, this@Canvas.size.height * 0.31f)
            }
            drawPath(
                path = check,
                color = colors.onAccent,
                style = Stroke(width = this.size.width * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        } else {
            val stroke = AssisterSizes.Stroke.control.toPx()
            drawRoundRect(
                color = colors.controlBorder,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(this.size.width - stroke, this.size.height - stroke),
                cornerRadius = cornerRadius,
                style = Stroke(width = stroke),
            )
        }
    }
}
