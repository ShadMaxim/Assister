package app.assister.core.database

import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class DesktopDataDirectoryTest {
    @Test
    fun usesApplicationSupportOnMacOs() {
        assertEquals(
            Path("/Users/test/Library/Application Support/Assister"),
            DesktopDataDirectory.path("Mac OS X", Path("/Users/test"), appData = null),
        )
    }

    @Test
    fun usesAppDataOnWindows() {
        assertEquals(
            Path("C:/Users/test/AppData/Roaming/Assister"),
            DesktopDataDirectory.path("Windows 11", Path("C:/Users/test"), "C:/Users/test/AppData/Roaming"),
        )
    }

    @Test
    fun fallsBackToWindowsUserHomeWhenAppDataIsUnavailable() {
        assertEquals(
            Path("C:/Users/test/AppData/Roaming/Assister"),
            DesktopDataDirectory.path("Windows 11", Path("C:/Users/test"), appData = null),
        )
    }

    @Test
    fun windowsProfilesAreIsolatedByTheirUserAppDataDirectories() {
        val first = DesktopDataDirectory.path("Windows 11", Path("C:/Users/Alice"), "C:/Users/Alice/AppData/Roaming")
        val second = DesktopDataDirectory.path("Windows 11", Path("C:/Users/Bob"), "C:/Users/Bob/AppData/Roaming")

        assertNotEquals(first, second)
        assertNotEquals(first.resolve("assister-room.db"), second.resolve("assister-room.db"))
    }
}
