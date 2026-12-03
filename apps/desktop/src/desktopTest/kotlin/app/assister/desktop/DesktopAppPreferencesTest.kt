package app.assister.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DesktopAppPreferencesTest {
    @Test fun windowsTrayCanBeInstalledOnlyWhenSystemTrayIsSupported() {
        val tray = WindowsSystemTray({}, {}, {}, {})
        val result = tray.install()
        if (result) tray.close()
        assertFalse(result && !java.awt.SystemTray.isSupported())
    }

    @Test fun hidesWindowWhenBackgroundModeIsEnabled() {
        assertEquals(MainWindowCloseAction.Hide, mainWindowCloseAction(backgroundModeEnabled = true))
    }

    @Test fun exitsWhenBackgroundModeIsDisabled() {
        assertEquals(MainWindowCloseAction.Exit, mainWindowCloseAction(backgroundModeEnabled = false))
    }
}
