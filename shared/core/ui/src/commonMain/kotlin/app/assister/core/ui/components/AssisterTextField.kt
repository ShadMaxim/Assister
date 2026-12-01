package app.assister.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import app.assister.core.ui.theme.AssisterSizes
import app.assister.core.ui.theme.AssisterSpacing
import app.assister.core.ui.theme.AssisterTheme

/**
 * Однострочное поле ввода в стиле «Командного центра». Enter на клавиатуре и «Готово»
 * на экранной клавиатуре вызывают [onSubmit]. [decoration] оборачивает поле вместе с подсказкой.
 */
@Composable
fun AssisterTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    decoration: (@Composable (content: @Composable () -> Unit) -> Unit)? = null,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shape = AssisterTheme.shapes.control
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.onPreviewKeyEvent { event ->
            if ((event.key == Key.Enter || event.key == Key.NumPadEnter) && event.type == KeyEventType.KeyDown) {
                if (!readOnly) onSubmit()
                true
            } else {
                false
            }
        },
        singleLine = true,
        readOnly = readOnly,
        textStyle = typography.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (!readOnly) onSubmit() }),
        decorationBox = { innerTextField ->
            val content: @Composable (Modifier) -> Unit = { fieldModifier ->
                Box(modifier = fieldModifier, contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = typography.body, color = colors.textMuted)
                    }
                    innerTextField()
                }
            }
            if (decoration != null) {
                decoration { content(Modifier) }
            } else {
                content(
                    Modifier.background(colors.surfaceRaised, shape)
                        .border(AssisterSizes.Stroke.hairline, colors.borderStrong, shape)
                        .padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.s),
                )
            }
        },
    )
}
