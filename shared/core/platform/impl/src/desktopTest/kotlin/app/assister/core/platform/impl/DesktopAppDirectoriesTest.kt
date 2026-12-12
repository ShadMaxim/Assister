package app.assister.core.platform.impl

import app.assister.core.platform.HostOs
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertFailsWith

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
            val a = "11111111-aaaa-4aaa-8aaa-111111111111"
            val b = "22222222-bbbb-4bbb-8bbb-222222222222"
            val first = directories.cloudDatabaseFile(a)
            val second = directories.cloudDatabaseFile(b)
            assertEquals(directory.resolve("profiles/cloud/$a/assister-room.db").toString(), first)
            assertEquals(first, directories.cloudDatabaseFile(a.uppercase()))
            assertNotEquals(first, second)
            assertNotEquals(first, directories.databaseFile)
            java.nio.file.Files.writeString(Path(first), "account-a")
            java.nio.file.Files.writeString(Path(second), "account-b")
            java.nio.file.Files.writeString(Path(directories.databaseFile), "local")
            assertEquals("account-a", java.nio.file.Files.readString(Path(first)))
            assertEquals("account-b", java.nio.file.Files.readString(Path(second)))
            assertEquals("local", java.nio.file.Files.readString(Path(directories.databaseFile)))
            assertFailsWith<IllegalArgumentException> { directories.cloudDatabaseFile("../../assister-room.db") }
            assertFailsWith<IllegalArgumentException> { directories.cloudDatabaseFile("not-an-account") }
            assertEquals(true, java.nio.file.Files.isDirectory(directory))
        } finally {
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
}
