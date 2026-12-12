package app.assister.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import app.assister.core.ui.components.clickableWithoutRipple
import app.assister.core.ui.theme.AssisterFormFactor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterShadows
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme
import app.assister.core.ui.theme.assisterShadow

private object AssisterUndoNoticeDimens {
    val toastMaxWidth = AssisterSizes.Desktop.toastMaxWidth
    val hairlineStroke = AssisterSizes.Stroke.hairline
    val spacingL = AssisterSpacing.l
    val spacingToast = AssisterSpacing.toast
    val spacingM = AssisterSpacing.m
    val toastIcon = AssisterSizes.Desktop.toastIcon
    val spacingXs = AssisterSpacing.xs
    val toastButton = AssisterSizes.Desktop.toastButton
}

const val UndoNoticeButtonTag = "undo-notice-button"

/**
 * Уведомление о выполненном действии с кнопкой «Отменить ⌘Z».
 * [destination] выделяется жирным после стрелки; пока [busy], кнопка недоступна; [error] показывается под текстом.
 */
@Composable
fun AssisterUndoNotice(
    message: String,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    destination: String? = null,
    busy: Boolean = false,
    error: String? = null,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shape = AssisterTheme.shapes.panel
    val undoShortcut = if (AssisterTheme.formFactor == AssisterFormFactor.Desktop) AssisterTheme.shortcuts.undo else ""
    Row(
        modifier = modifier.widthIn(max = AssisterUndoNoticeDimens.toastMaxWidth)
            .assisterShadow(AssisterShadows.toast, shape)
            .background(colors.surfaceToast, shape)
            .border(AssisterUndoNoticeDimens.hairlineStroke, colors.borderStrong, shape)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(start = AssisterUndoNoticeDimens.spacingL, end = AssisterUndoNoticeDimens.spacingToast, top = AssisterUndoNoticeDimens.spacingM, bottom = AssisterUndoNoticeDimens.spacingM),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AssisterUndoNoticeDimens.spacingToast),
        content = {
            val accent = colors.accent
            Canvas(Modifier.size(AssisterUndoNoticeDimens.toastIcon)) {
                val check = Path().apply {
                    moveTo(size.width * 5 / 24, size.height * 12 / 24)
                    lineTo(size.width * 10 / 24, size.height * 17 / 24)
                    lineTo(size.width * 19 / 24, size.height * 7 / 24)
                }
                drawPath(check, accent, style = Stroke(width = size.width * 2.4f / 24, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(AssisterUndoNoticeDimens.spacingXs)) {
                // Сокращается только текст действия: место назначения остаётся видимым.
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(message, Modifier.weight(1f, fill = false), style = typography.body, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (destination != null) {
                        val text = buildAnnotatedString {
                            append(" → ")
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(destination) }
                        }
                        Text(text, style = typography.body, color = colors.textPrimary, maxLines = 1)
                    }
                }
                if (error != null) Text(error, style = typography.caption, color = colors.danger)
            }
            val label = buildAnnotatedString {
                append("Отменить")
                if (undoShortcut.isNotEmpty()) {
                    append(" ")
                    withStyle(typography.meta.toSpanStyle().copy(color = colors.textMuted)) { append(undoShortcut) }
                }
            }
            Text(
                text = label,
                modifier = Modifier.testTag(UndoNoticeButtonTag)
                    .height(AssisterUndoNoticeDimens.toastButton)
                    .background(colors.borderStrong, AssisterTheme.shapes.item)
                    .semantics { contentDescription = "Отменить действие" }
                    .clickableWithoutRipple(enabled = !busy, role = Role.Button, onClick = onUndo)
                    .padding(horizontal = AssisterUndoNoticeDimens.spacingM)
                    .wrapContentHeight(Alignment.CenterVertically),
                style = typography.body,
                color = colors.textPrimary,
                maxLines = 1,
            )
        },
    )
}

@Composable
@Preview(name = "Перенос", widthDp = 620)
private fun AssisterUndoNotice_DestinationPreview() {
    AssisterPreview {
        AssisterUndoNotice("Перемещено «Подготовить релиз»", {}, destination = "Android · Следующая неделя")
    }
}

@Composable
@Preview(name = "Отмена выполняется", widthDp = 450)
private fun AssisterUndoNotice_BusyPreview() {
    AssisterPreview {
        AssisterUndoNotice("Выполнено «Прогнать тесты»", {}, busy = true)
    }
}

@Composable
@Preview(name = "Ошибка отмены", widthDp = 450)
private fun AssisterUndoNotice_ErrorPreview() {
    AssisterPreview {
        AssisterUndoNotice("Выполнено «Прогнать тесты»", {}, error = "Не удалось отменить действие.")
    }
}

@Composable
@Preview(name = "Без места назначения", widthDp = 450)
private fun AssisterUndoNotice_PlainPreview() {
    AssisterPreview {
        AssisterUndoNotice("Удалено «Прогнать тесты»", {})
    }
}

@Composable
@Preview(name = "Длинный текст", widthDp = 620)
private fun AssisterUndoNotice_LongPreview() {
    AssisterPreview {
        AssisterUndoNotice("Перемещено «Подготовить релиз Compose Multiplatform для macOS и Windows с подписью»", {}, destination = "Android · Следующая неделя")
    }
}
