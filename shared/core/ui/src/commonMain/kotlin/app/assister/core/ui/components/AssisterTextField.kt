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
 * на экранной клавиатуре вызывают [onSubmit].
 */
@Composable
fun AssisterTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AssisterTheme.colors
    val typography = AssisterTheme.typography
    val shape = AssisterTheme.shapes.control
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.onPreviewKeyEvent { event ->
            if (event.key == Key.Enter && event.type == KeyEventType.KeyDown) {
                onSubmit()
                true
            } else {
                false
            }
        },
        singleLine = true,
        textStyle = typography.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .background(colors.surfaceRaised, shape)
                    .border(AssisterSizes.Stroke.hairline, colors.borderStrong, shape)
                    .padding(horizontal = AssisterSpacing.m, vertical = AssisterSpacing.s),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(placeholder, style = typography.body, color = colors.textMuted)
                }
                innerTextField()
            }
        },
    )
}
