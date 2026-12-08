package app.assister.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Семантические цвета Assister. Источник значений — группа `color` в `design/tokens.json`,
 * назначение каждого цвета описано в `design/DESIGN.md`.
 */
@Immutable
data class AssisterColors(
    val bgBase: Color,
    val bgSunken: Color,
    val surfaceSidebar: Color,
    val surfaceRaised: Color,
    val surfaceSelected: Color,
    val chipSelected: Color,
    val chipSelectedBorder: Color,
    val surfaceMuted: Color,
    val surfaceToast: Color,
    val borderSubtle: Color,
    val borderDefault: Color,
    val borderStrong: Color,
    val track: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val textDone: Color,
    val controlBorder: Color,
    val controlOff: Color,
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val accentSoft: Color,
    val accentHighlight: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val scrim: Color,
    val projects: ProjectColors,
)

/** Цвета, которые пользователь выбирает для проектов. */
@Immutable
data class ProjectColors(
    val green: Color,
    val blue: Color,
    val yellow: Color,
    val pink: Color,
    val violet: Color,
    val teal: Color,
) {
    val all: List<Color> get() = listOf(green, blue, yellow, pink, violet, teal)
}

/** Единственная спроектированная схема — тёмная. Светлая пока не нарисована. */
val DarkAssisterColors = AssisterColors(
    bgBase = Color(0xFF0E1014),
    bgSunken = Color(0xFF0A0C0F),
    surfaceSidebar = Color(0xFF12151B),
    surfaceRaised = Color(0xFF171B22),
    surfaceSelected = Color(0xFF1F2530),
    chipSelected = Color(0xFF34414B),
    chipSelectedBorder = Color(0xFF637580),
    surfaceMuted = Color(0xFF1C212A),
    surfaceToast = Color(0xFF1F242D),
    borderSubtle = Color(0xFF1A1F27),
    borderDefault = Color(0xFF222832),
    borderStrong = Color(0xFF2B3240),
    track = Color(0xFF262C36),
    textPrimary = Color(0xFFE7EAF0),
    textSecondary = Color(0xFFC9CFDA),
    textMuted = Color(0xFF9AA3B2),
    textDone = Color(0xFF7D8594),
    controlBorder = Color(0xFF6B7484),
    controlOff = Color(0xFF3A4150),
    accent = Color(0xFFC6F36B),
    onAccent = Color(0xFF0E1014),
    accentText = Color(0xFFE2FBB5),
    accentSoft = Color(0xFF1C2A14),
    accentHighlight = Color(0xFF3B4A1E),
    warning = Color(0xFFF5B544),
    warningSoft = Color(0xFF2A2214),
    danger = Color(0xFFFF7A6B),
    dangerSoft = Color(0xFF2E1A18),
    scrim = Color(0x9E050608),
    projects = ProjectColors(
        green = Color(0xFF4ADE80),
        blue = Color(0xFF60A5FA),
        yellow = Color(0xFFFBBF24),
        pink = Color(0xFFF472B6),
        violet = Color(0xFFA78BFA),
        teal = Color(0xFF2DD4BF),
    ),
)
