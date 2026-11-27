package app.assister.core.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.assister.core.ui.resources.Res
import app.assister.core.ui.resources.inter_medium
import app.assister.core.ui.resources.inter_regular
import app.assister.core.ui.resources.inter_semibold
import app.assister.core.ui.resources.jetbrainsmono_medium
import app.assister.core.ui.resources.jetbrainsmono_regular
import org.jetbrains.compose.resources.Font

/**
 * Шрифты темы: [sans] для содержимого и [mono] для служебных данных.
 * Файлы лежат в `composeResources/font`, лицензии SIL OFL — в `composeResources/files/licenses`.
 */
@Immutable
data class AssisterFonts(
    val sans: FontFamily,
    val mono: FontFamily,
) {
    companion object {
        /** Системные семейства — для тестов и для случая, когда ресурсы недоступны. */
        val System = AssisterFonts(sans = FontFamily.SansSerif, mono = FontFamily.Monospace)
    }
}

/** Inter (Regular, Medium, SemiBold) и JetBrains Mono (Regular, Medium) из ресурсов модуля. */
@Composable
fun rememberAssisterFonts(): AssisterFonts {
    val interRegular = Font(Res.font.inter_regular, FontWeight.Normal)
    val interMedium = Font(Res.font.inter_medium, FontWeight.Medium)
    val interSemiBold = Font(Res.font.inter_semibold, FontWeight.SemiBold)
    val monoRegular = Font(Res.font.jetbrainsmono_regular, FontWeight.Normal)
    val monoMedium = Font(Res.font.jetbrainsmono_medium, FontWeight.Medium)
    return remember(interRegular, interMedium, interSemiBold, monoRegular, monoMedium) {
        AssisterFonts(
            sans = FontFamily(interRegular, interMedium, interSemiBold),
            mono = FontFamily(monoRegular, monoMedium),
        )
    }
}
