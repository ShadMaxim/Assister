package app.assister.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopAppPreferencesTest {
    @Test fun hidesWindowWhenBackgroundModeIsEnabled() {
        assertEquals(MainWindowCloseAction.Hide, mainWindowCloseAction(backgroundModeEnabled = true))
    }

    @Test fun exitsWhenBackgroundModeIsDisabled() {
        assertEquals(MainWindowCloseAction.Exit, mainWindowCloseAction(backgroundModeEnabled = false))
    }
}
