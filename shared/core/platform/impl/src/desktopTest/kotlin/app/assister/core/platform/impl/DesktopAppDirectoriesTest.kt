package app.assister.core.platform.impl

import app.assister.core.platform.HostOs
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class DesktopAppDirectoriesTest {
    @Test
    fun detectsHostOsFromOsName() {
        assertEquals(HostOs.MacOs, hostOsOf("Mac OS X"))
        assertEquals(HostOs.Windows, hostOsOf("Windows 11"))
        assertEquals(HostOs.Linux, hostOsOf("Linux"))
    }

    @Test
    fun usesApplicationSupportOnMacOs() {
        assertEquals(
            Path("/Users/test/Library/Application Support/Assister"),
            desktopDataDirectory(HostOs.MacOs, Path("/Users/test"), appData = null),
        )
    }

    @Test
    fun usesAppDataOnWindows() {
        assertEquals(
            Path("C:/Users/test/AppData/Roaming/Assister"),
            desktopDataDirectory(HostOs.Windows, Path("C:/Users/test"), "C:/Users/test/AppData/Roaming"),
        )
    }

    @Test
    fun fallsBackToWindowsUserHomeWhenAppDataIsUnavailable() {
        assertEquals(
            Path("C:/Users/test/AppData/Roaming/Assister"),
            desktopDataDirectory(HostOs.Windows, Path("C:/Users/test"), appData = null),
        )
    }

    @Test
    fun windowsProfilesAreIsolatedByTheirUserAppDataDirectories() {
        val first = desktopDataDirectory(HostOs.Windows, Path("C:/Users/Alice"), "C:/Users/Alice/AppData/Roaming")
        val second = desktopDataDirectory(HostOs.Windows, Path("C:/Users/Bob"), "C:/Users/Bob/AppData/Roaming")

        assertNotEquals(first, second)
        assertNotEquals(first.resolve("assister-room.db"), second.resolve("assister-room.db"))
    }

    @Test
    fun profileFilesStayInTheDataDirectory() {
        val home = kotlin.io.path.createTempDirectory("assister-home")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        try {
            val directories = DesktopAppDirectories(HostOs.MacOs)
            val directory = home.resolve("Library/Application Support/Assister")
            assertEquals(directory.resolve("assister-room.db").toString(), directories.databaseFile)
            assertEquals(directory.resolve("assister.db").toString(), directories.prototypeFile)
            assertEquals(true, java.nio.file.Files.isDirectory(directory))
        } finally {
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
}
