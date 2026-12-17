package app.assister.android

import app.assister.core.resources.Res
import app.assister.core.resources.common_cancel
import app.assister.core.resources.settings_title
import java.util.Locale
import org.jetbrains.compose.resources.getString

/** Только для отдельного процесса h06test. Язык эмулятора не меняется. */
internal suspend fun checkLocalizedStrings() {
    val original = Locale.getDefault()
    try {
        Locale.setDefault(Locale.forLanguageTag("ru-RU"))
        check(getString(Res.string.settings_title) == "Настройки")
        Locale.setDefault(Locale.US)
        check(getString(Res.string.settings_title) == "Settings")
        check(getString(Res.string.common_cancel) == "Отмена")
        Locale.setDefault(Locale.JAPAN)
        check(getString(Res.string.settings_title) == "Настройки")
    } finally {
        Locale.setDefault(original)
    }
}
