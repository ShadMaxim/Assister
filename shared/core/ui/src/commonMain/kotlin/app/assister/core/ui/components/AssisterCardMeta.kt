package app.assister.core.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterTheme

/** Элемент строки метаданных карточки: видимый текст, описание для диктора и вид. */
data class CardMetaPart(val text: String, val description: String, val kind: Kind) {
    enum class Kind { Plain, Danger, Warning }
}

/**
 * Части строки метаданных в порядке макета: дедлайн · чек-лист · комментарии · переносы.
 * В список попадают только доступные данные; просрочка у выполненной карточки не показывается.
 */
fun cardMetaParts(
    deadline: String?,
    isOverdue: Boolean,
    isDone: Boolean,
    checklistDone: Int,
    checklistTotal: Int,
    commentCount: Int,
    carryCount: Int,
): List<CardMetaPart> = buildList {
    if (deadline != null) {
        val overdue = isOverdue && !isDone
        add(CardMetaPart(
            text = if (overdue) "до $deadline · просрочено" else "до $deadline",
            description = if (overdue) "срок $deadline, просрочено" else "срок $deadline",
            kind = if (overdue) CardMetaPart.Kind.Danger else CardMetaPart.Kind.Plain,
        ))
    }
    if (checklistTotal > 0) add(CardMetaPart("[$checklistDone/$checklistTotal]", "чек-лист $checklistDone из $checklistTotal", CardMetaPart.Kind.Plain))
    if (commentCount > 0) add(CardMetaPart("$commentCount комм", "комментариев: $commentCount", CardMetaPart.Kind.Plain))
    if (carryCount > 0) add(CardMetaPart("↻$carryCount", "перенесена $carryCount ${times(carryCount)}", CardMetaPart.Kind.Warning))
}

private fun times(count: Int): String = when {
    count % 100 in 12..14 -> "раз"
    count % 10 in 2..4 -> "раза"
    else -> "раз"
}

/**
 * Строка метаданных карточки. Разделитель « · » стоит только между имеющимися элементами и не начинает строку;
 * если строка не помещается, переносятся целые элементы. У выполненной карточки цвета приглушены.
 */
@Composable
fun AssisterCardMeta(parts: List<CardMetaPart>, isDone: Boolean = false, modifier: Modifier = Modifier) {
    if (parts.isEmpty()) return
    val colors = AssisterTheme.colors
    val style = AssisterTheme.typography.caption
    Layout(
        content = {
            parts.forEach { part ->
                val color: Color = when {
                    isDone -> colors.textDone
                    part.kind == CardMetaPart.Kind.Danger -> colors.danger
                    part.kind == CardMetaPart.Kind.Warning -> colors.warning
                    else -> colors.textMuted
                }
                Text(part.text, Modifier.semantics { contentDescription = part.description }, style = style, color = color)
            }
            repeat(parts.size - 1) {
                Text(" · ", Modifier.clearAndSetSemantics {}, style = style, color = if (isDone) colors.textDone else colors.textMuted)
            }
        },
        modifier = modifier,
        measurePolicy = { measurables, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val items = measurables.take(parts.size).map { it.measure(loose) }
            val separators = measurables.drop(parts.size).map { it.measure(loose) }
            val maxWidth = constraints.maxWidth
            // Позиции: элемент i и разделитель перед ним (null в начале строки).
            data class Slot(val x: Int, val y: Int, val separatorX: Int?)
            val slots = mutableListOf<Slot>()
            var x = 0; var y = 0; var lineHeight = 0; var width = 0
            items.forEachIndexed { index, item ->
                val separator = separators.getOrNull(index - 1)
                val withSeparator = (separator?.width ?: 0) + item.width
                if (index == 0 || x + withSeparator > maxWidth) {
                    if (index > 0) { y += lineHeight; lineHeight = 0 }
                    slots += Slot(0, y, null); x = item.width
                } else {
                    slots += Slot(x + separator!!.width, y, x); x += withSeparator
                }
                lineHeight = maxOf(lineHeight, item.height)
                width = maxOf(width, minOf(x, maxWidth))
            }
            layout(width, y + lineHeight) {
                items.forEachIndexed { index, item ->
                    val slot = slots[index]
                    slot.separatorX?.let { separators[index - 1].placeRelative(it, slot.y) }
                    item.placeRelative(slot.x, slot.y)
                }
            }
        },
    )
}

@Composable
@Preview(name = "Срок и чек-лист", widthDp = 285)
private fun AssisterCardMeta_UpcomingPreview() {
    AssisterPreview {
        AssisterCardMeta(
            parts = cardMetaParts(
                deadline = "04.12",
                isOverdue = false,
                isDone = false,
                checklistDone = 2,
                checklistTotal = 3,
                commentCount = 1,
                carryCount = 2,
            ),
            isDone = false,
        )
    }
}

@Composable
@Preview(name = "Просрочка и перенос строки", widthDp = 192)
private fun AssisterCardMeta_OverduePreview() {
    AssisterPreview {
        AssisterCardMeta(
            parts = cardMetaParts(
                deadline = "27.11",
                isOverdue = true,
                isDone = false,
                checklistDone = 2,
                checklistTotal = 3,
                commentCount = 1,
                carryCount = 2,
            ),
            isDone = false,
        )
    }
}

@Composable
@Preview(name = "Выполненная карточка", widthDp = 260)
private fun AssisterCardMeta_DonePreview() {
    AssisterPreview {
        AssisterCardMeta(
            parts = cardMetaParts(
                deadline = "27.11",
                isOverdue = true,
                isDone = true,
                checklistDone = 2,
                checklistTotal = 3,
                commentCount = 1,
                carryCount = 2,
            ),
            isDone = true,
        )
    }
}

@Composable
@Preview(name = "Только срок", widthDp = 285)
private fun AssisterCardMeta_DeadlineOnlyPreview() {
    AssisterPreview {
        AssisterCardMeta(cardMetaParts("04.12", isOverdue = false, isDone = false, checklistDone = 0, checklistTotal = 0, commentCount = 0, carryCount = 0))
    }
}

@Composable
@Preview(name = "Без срока: комментарии и перенос", widthDp = 285)
private fun AssisterCardMeta_NoDeadlinePreview() {
    AssisterPreview {
        AssisterCardMeta(cardMetaParts(null, isOverdue = false, isDone = false, checklistDone = 0, checklistTotal = 0, commentCount = 3, carryCount = 1))
    }
}
