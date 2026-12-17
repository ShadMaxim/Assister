package app.assister.core.resources

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

class StringsTest {
    @Test
    fun localizedAndDefaultStrings() = runBlocking {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ru-RU"))
            assertEquals("Настройки", getString(Res.string.settings_title))
            Locale.setDefault(Locale.US)
            assertEquals("Settings", getString(Res.string.settings_title))
            assertEquals("Отмена", getString(Res.string.common_cancel))
            Locale.setDefault(Locale.JAPAN)
            assertEquals("Настройки", getString(Res.string.settings_title))
        } finally {
            Locale.setDefault(original)
        }
    }
}
