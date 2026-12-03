package app.assister.core.system.impl

import app.assister.core.system.LoginItemStatus
import app.assister.core.system.impl.macos.loginItemHelperPath
import app.assister.core.system.impl.macos.parseLoginItemStatus
import app.assister.core.system.impl.windows.WindowsLoginItemService
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class LoginItemServiceTest {
    @Test fun windowsLoginItemServiceUsesCurrentUserRunKeyAndExecutablePath() {
        val commands = mutableListOf<List<String>>()
        val service = WindowsLoginItemService(
            execute = { command -> commands += command; 0 to "OK" },
            executable = "C:\\Program Files\\Assister\\Assister.exe",
        )
        assertEquals(LoginItemStatus.Enabled, service.setEnabled(true))
        assertEquals("reg", commands.single()[0])
        assertEquals("HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run", commands.single()[2])
        assertEquals("C:\\Program Files\\Assister\\Assister.exe", commands.single()[8])
    }

    @Test fun parsesServiceManagementProtocol() {
        assertEquals(LoginItemStatus.Enabled, parseLoginItemStatus("status=enabled"))
        assertEquals(LoginItemStatus.Disabled, parseLoginItemStatus("status=disabled"))
        assertEquals(LoginItemStatus.RequiresApproval, parseLoginItemStatus("status=requires_approval"))
        assertEquals(LoginItemStatus.Unavailable, parseLoginItemStatus("status=unavailable"))
        assertEquals("denied", assertIs<LoginItemStatus.Failed>(parseLoginItemStatus("error=denied")).message)
        assertNull(parseLoginItemStatus("unexpected"))
    }

    @Test fun findsNativeBridgeOnlyInsideAppBundle() {
        assertEquals(
            Path.of("/Applications/Assister.app/Contents/MacOS/liblogin-item-bridge.dylib"),
            loginItemHelperPath("/Applications/Assister.app/Contents/MacOS/Assister"),
        )
        assertNull(loginItemHelperPath("/usr/bin/java"))
    }
}
