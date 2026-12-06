package app.assister.quickadd.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import app.assister.core.ui.theme.AssisterTheme
import app.assister.quickadd.api.QuickAddToken
import app.assister.quickadd.api.QuickAddTokenKind
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.preview.AssisterPreview
import app.assister.quickadd.ui.preview.previewQuickAdd

/** Поле быстрого ввода: `#проект` и «до …» выделяются цветом токенов, пока разбор соответствует тексту. */
@Composable
fun QuickAddInput(
    value: TextFieldValue,
    tokens: List<QuickAddToken>,
    onValueChange: (TextFieldValue) -> Unit,
    readOnly: Boolean,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null,
) {
    val colors = AssisterTheme.colors
    val style = AssisterTheme.typography.quickAddInput
    val project = SpanStyle(color = colors.accentText, background = colors.accentSoft)
    val date = SpanStyle(color = colors.warning, background = colors.warningSoft)
    val transformation = VisualTransformation { text ->
        val styled = buildAnnotatedString {
            append(text.text)
            tokens.forEach { token ->
                if (token.end <= text.length && token.start < token.end) {
                    addStyle(if (token.kind == QuickAddTokenKind.Project) project else date, token.start, token.end)
                }
            }
        }
        TransformedText(styled, OffsetMapping.Identity)
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.semantics { contentDescription = "Текст задачи" },
        readOnly = readOnly,
        singleLine = true,
        keyboardOptions = if (onSubmit != null) KeyboardOptions(imeAction = ImeAction.Done) else KeyboardOptions.Default,
        keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }),
        textStyle = style.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        visualTransformation = transformation,
        decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) Text("Что нужно сделать?", style = style, color = colors.textMuted)
                field()
            }
        },
    )
}

fun TextFieldValue.withText(text: String): TextFieldValue =
    if (this.text == text) this else copy(AnnotatedString(text), TextRange(text.length))

@Composable
@Preview(name = "Пусто", widthDp = 600)
private fun QuickAddInput_EmptyPreview() {
    AssisterPreview { QuickAddInput(TextFieldValue(""), emptyList(), {}, readOnly = false) }
}

@Composable
@Preview(name = "Токены проекта и даты", widthDp = 600)
private fun QuickAddInput_TokensPreview() {
    AssisterPreview { QuickAddInput(TextFieldValue(previewQuickAdd.text), previewQuickAdd.tokens, {}, readOnly = false) }
}

@Composable
@Preview(name = "Только чтение", widthDp = 600)
private fun QuickAddInput_ReadOnlyPreview() {
    AssisterPreview { QuickAddInput(TextFieldValue(previewQuickAdd.text), previewQuickAdd.tokens, {}, readOnly = true) }
}
