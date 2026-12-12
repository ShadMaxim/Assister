package app.assister.core.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.shape.RoundedCornerShape
import app.assister.core.ui.components.NoRippleIndication
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import app.assister.core.ui.components.AssisterStateMessage
import app.assister.core.ui.preview.AssisterPreview
import app.assister.core.ui.theme.AssisterFormFactor

/** Форм-фактор определяет размеры текста: desktop или телефон. Цвета и формы общие. */
enum class AssisterFormFactor { Desktop, Mobile }

private val LocalAssisterFormFactor = staticCompositionLocalOf { AssisterFormFactor.Desktop }
private val LocalAssisterColors = staticCompositionLocalOf { DarkAssisterColors }
private val LocalAssisterTypography = staticCompositionLocalOf {
    assisterTypography(AssisterFormFactor.Desktop, AssisterFonts.System)
}
private val LocalAssisterShapes = staticCompositionLocalOf { DefaultAssisterShapes }

/**
 * Тема Assister. Даёт токены через [AssisterTheme.colors], [AssisterTheme.typography]
 * и [AssisterTheme.shapes] и настраивает [MaterialTheme], чтобы стандартные компоненты
 * Material 3 сразу выглядели в стиле дизайна. [shortcuts] — подписи сочетаний клавиш ОС.
 */
@Composable
fun AssisterTheme(
    formFactor: AssisterFormFactor,
    fonts: AssisterFonts = rememberAssisterFonts(),
    shortcuts: ShortcutLabels = ShortcutLabels.MacOs,
    content: @Composable () -> Unit,
) {
    val colors = DarkAssisterColors
    val typography = remember(formFactor, fonts) { assisterTypography(formFactor, fonts) }
    val shapes = DefaultAssisterShapes
    CompositionLocalProvider(
        LocalAssisterFormFactor provides formFactor,
        LocalAssisterColors provides colors,
        LocalAssisterTypography provides typography,
        LocalAssisterShapes provides shapes,
        LocalShortcutLabels provides shortcuts,
        content = {
            MaterialTheme(
                colorScheme = remember(colors) { colors.toMaterialColorScheme() },
                typography = remember(typography) { typography.toMaterialTypography() },
                shapes = remember { materialShapes() },
                content = {
                    CompositionLocalProvider(LocalContentColor provides colors.textPrimary, LocalIndication provides NoRippleIndication, LocalRippleConfiguration provides null, content = content)
                },
            )
        },
    )
}

object AssisterTheme {
    val formFactor: AssisterFormFactor
        @Composable @ReadOnlyComposable get() = LocalAssisterFormFactor.current

    val colors: AssisterColors
        @Composable @ReadOnlyComposable get() = LocalAssisterColors.current

    val typography: AssisterTypography
        @Composable @ReadOnlyComposable get() = LocalAssisterTypography.current

    val shapes: AssisterShapes
        @Composable @ReadOnlyComposable get() = LocalAssisterShapes.current

    val shortcuts: ShortcutLabels
        @Composable @ReadOnlyComposable get() = LocalShortcutLabels.current
}

internal fun AssisterColors.toMaterialColorScheme(): ColorScheme = darkColorScheme(
    primary = accent,
    onPrimary = onAccent,
    primaryContainer = accentSoft,
    onPrimaryContainer = accentText,
    inversePrimary = accentHighlight,
    secondary = textSecondary,
    onSecondary = bgBase,
    secondaryContainer = surfaceSelected,
    onSecondaryContainer = textPrimary,
    tertiary = warning,
    onTertiary = bgBase,
    tertiaryContainer = warningSoft,
    onTertiaryContainer = warning,
    background = bgBase,
    onBackground = textPrimary,
    surface = surfaceRaised,
    onSurface = textPrimary,
    surfaceVariant = surfaceMuted,
    onSurfaceVariant = textMuted,
    surfaceTint = Color.Transparent,
    inverseSurface = textPrimary,
    inverseOnSurface = bgBase,
    error = danger,
    onError = bgBase,
    errorContainer = dangerSoft,
    onErrorContainer = danger,
    outline = borderStrong,
    outlineVariant = borderDefault,
    scrim = scrim,
    surfaceBright = surfaceSelected,
    surfaceDim = bgBase,
    surfaceContainerLowest = bgSunken,
    surfaceContainerLow = surfaceSidebar,
    surfaceContainer = surfaceRaised,
    surfaceContainerHigh = surfaceMuted,
    surfaceContainerHighest = surfaceSelected,
)

internal fun AssisterTypography.toMaterialTypography(): Typography {
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = heroTitle.fontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = heroTitle.fontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = heroTitle.fontFamily),
        headlineLarge = heroTitle,
        headlineMedium = heroTitle,
        headlineSmall = heroTitle,
        titleLarge = panelTitle,
        titleMedium = screenTitle,
        titleSmall = bodyStrong,
        bodyLarge = body,
        bodyMedium = body,
        bodySmall = caption,
        labelLarge = bodyStrong,
        labelMedium = caption,
        labelSmall = meta,
    )
}

private fun materialShapes() = Shapes(
    extraSmall = RoundedCornerShape(AssisterRadius.tag),
    small = RoundedCornerShape(AssisterRadius.control),
    medium = RoundedCornerShape(AssisterRadius.popover),
    large = RoundedCornerShape(AssisterRadius.dialog),
    extraLarge = RoundedCornerShape(AssisterRadius.sheet),
)

@Composable
@Preview(name = "Desktop")
private fun AssisterTheme_DesktopPreview() {
    AssisterPreview(formFactor = AssisterFormFactor.Desktop) {
        AssisterStateMessage("Подготовить релиз Compose")
    }
}

@Composable
@Preview(name = "Android")
private fun AssisterTheme_AndroidPreview() {
    AssisterPreview(formFactor = AssisterFormFactor.Mobile) {
        AssisterStateMessage("Подготовить релиз Compose")
    }
}
