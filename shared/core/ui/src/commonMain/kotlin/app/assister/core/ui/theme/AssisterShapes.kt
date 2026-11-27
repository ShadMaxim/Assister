package app.assister.core.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp

/** Радиусы скругления. Источник значений — группа `radius` в `design/tokens.json`. */
object AssisterRadius {
    val tag = 4.dp
    val item = 6.dp
    val card = 7.dp
    val control = 8.dp
    val panel = 10.dp
    val popover = 12.dp
    val dialog = 14.dp
    val chip = 18.dp
    val sheet = 24.dp
}

@Immutable
data class AssisterShapes(
    val tag: CornerBasedShape,
    val item: CornerBasedShape,
    val card: CornerBasedShape,
    val control: CornerBasedShape,
    val panel: CornerBasedShape,
    val popover: CornerBasedShape,
    val dialog: CornerBasedShape,
    val chip: CornerBasedShape,
    /** Нижняя панель Android: скруглены только верхние углы. */
    val sheet: CornerBasedShape,
)

val DefaultAssisterShapes = AssisterShapes(
    tag = RoundedCornerShape(AssisterRadius.tag),
    item = RoundedCornerShape(AssisterRadius.item),
    card = RoundedCornerShape(AssisterRadius.card),
    control = RoundedCornerShape(AssisterRadius.control),
    panel = RoundedCornerShape(AssisterRadius.panel),
    popover = RoundedCornerShape(AssisterRadius.popover),
    dialog = RoundedCornerShape(AssisterRadius.dialog),
    chip = RoundedCornerShape(AssisterRadius.chip),
    sheet = RoundedCornerShape(topStart = AssisterRadius.sheet, topEnd = AssisterRadius.sheet),
)
