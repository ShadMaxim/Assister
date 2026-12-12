package app.assister.core.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset

/** Рисует тень из токенов `shadow` под элементом формы [shape]. */
fun Modifier.assisterShadow(shadow: AssisterShadow, shape: Shape): Modifier = dropShadow(
    shape = shape,
    shadow = Shadow(radius = shadow.blur, color = shadow.color, spread = shadow.spread, offset = DpOffset(shadow.offsetX, shadow.offsetY)),
)
