package app.assister.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Текстовые стили Assister. Источник значений — группа `type` в `design/tokens.json`.
 * Стили [columnTitle] и [label] в дизайне набираются прописными: текст переводится
 * в верхний регистр вызывающим кодом, в [TextStyle] такого свойства нет.
 */
@Immutable
data class AssisterTypography(
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val caption: TextStyle,
    val listTitle: TextStyle,
    val screenTitle: TextStyle,
    val searchInput: TextStyle,
    val quickAddInput: TextStyle,
    val panelTitle: TextStyle,
    val heroTitle: TextStyle,
    val columnTitle: TextStyle,
    val label: TextStyle,
    val meta: TextStyle,
    val number: TextStyle,
)

fun assisterTypography(formFactor: AssisterFormFactor, fonts: AssisterFonts): AssisterTypography {
    val sans = fonts.sans
    val mono = fonts.mono
    val columnTitle = style(sans, FontWeight.SemiBold, 13, 18, letterSpacing = 0.04.em)
    val label = style(mono, FontWeight.Medium, 12, 16)
    val meta = style(mono, FontWeight.Normal, 12, 16)
    val caption = style(sans, FontWeight.Normal, 13, 18)
    val heroTitle = style(sans, FontWeight.SemiBold, 26, 32)
    return when (formFactor) {
        AssisterFormFactor.Desktop -> AssisterTypography(
            body = style(sans, FontWeight.Normal, 14, 20),
            bodyStrong = style(sans, FontWeight.SemiBold, 14, 20),
            caption = caption,
            listTitle = style(sans, FontWeight.Normal, 14, 20),
            screenTitle = style(sans, FontWeight.SemiBold, 18, 24),
            searchInput = style(sans, FontWeight.Normal, 16, 22),
            quickAddInput = style(sans, FontWeight.Normal, 18, 26),
            panelTitle = style(sans, FontWeight.SemiBold, 20, 26),
            heroTitle = heroTitle,
            columnTitle = columnTitle,
            label = label,
            meta = meta,
            number = style(mono, FontWeight.Normal, 22, 28),
        )
        AssisterFormFactor.Mobile -> AssisterTypography(
            body = style(sans, FontWeight.Normal, 16, 22),
            bodyStrong = style(sans, FontWeight.SemiBold, 16, 22),
            caption = caption,
            listTitle = style(sans, FontWeight.Normal, 16, 22),
            screenTitle = style(sans, FontWeight.SemiBold, 22, 28),
            searchInput = style(sans, FontWeight.Normal, 16, 22),
            quickAddInput = style(sans, FontWeight.Normal, 18, 26),
            panelTitle = style(sans, FontWeight.SemiBold, 22, 28),
            heroTitle = heroTitle,
            columnTitle = columnTitle,
            label = label,
            meta = meta,
            number = style(mono, FontWeight.Normal, 28, 34),
        )
    }
}

private fun style(
    family: FontFamily,
    weight: FontWeight,
    size: Int,
    lineHeight: Int,
    letterSpacing: TextUnit = TextUnit.Unspecified,
) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = letterSpacing,
)
