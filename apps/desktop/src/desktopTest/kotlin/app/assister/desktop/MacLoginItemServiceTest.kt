package app.assister.desktop

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class MacLoginItemServiceTest {
    @Test fun windowsLoginItemServiceUsesCurrentUserRunKeyAndExecutablePath() {
        val commands = mutableListOf<List<String>>()
        val service = WindowsLoginItemService(
            execute = { command -> commands += command; 0 to "OK" },
            executable = "C:\\Program Files\\Assister\\Assister.exe",
        )
        assertEquals(LoginItemState.Enabled, service.setEnabled(true))
        assertEquals("reg", commands.single()[0])
        assertEquals("HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run", commands.single()[2])
        assertEquals("C:\\Program Files\\Assister\\Assister.exe", commands.single()[8])
    }

    @Test fun parsesServiceManagementProtocol() {
        assertEquals(LoginItemState.Enabled, parseLoginItemState("status=enabled"))
        assertEquals(LoginItemState.Disabled, parseLoginItemState("status=disabled"))
        assertEquals(LoginItemState.RequiresApproval, parseLoginItemState("status=requires_approval"))
        assertEquals(LoginItemState.Unavailable, parseLoginItemState("status=unavailable"))
        assertEquals("denied", assertIs<LoginItemState.Failed>(parseLoginItemState("error=denied")).message)
        assertNull(parseLoginItemState("unexpected"))
    }

    @Test fun findsNativeBridgeOnlyInsideAppBundle() {
        assertEquals(
            Path.of("/Applications/Assister.app/Contents/MacOS/liblogin-item-bridge.dylib"),
            loginItemHelperPath("/Applications/Assister.app/Contents/MacOS/Assister"),
        )
        assertNull(loginItemHelperPath("/usr/bin/java"))
    }

    @Test fun keepsPreferenceOnFailureAndPersistsAcceptedChoice() {
        val preferences = FakePreferences()
        val controller = LoginItemPreferenceController(preferences, FakeLoginItemService(LoginItemState.RequiresApproval))
        assertEquals(LoginItemState.RequiresApproval, controller.setEnabled(true))
        assertEquals(true, preferences.launchAtLoginEnabled())

        val failed = LoginItemPreferenceController(preferences, FakeLoginItemService(LoginItemState.Failed("denied")))
        assertIs<LoginItemState.Failed>(failed.setEnabled(false))
        assertEquals(true, preferences.launchAtLoginEnabled())

        val disabled = LoginItemPreferenceController(preferences, FakeLoginItemService(LoginItemState.Disabled))
        assertEquals(LoginItemState.Disabled, disabled.setEnabled(false))
        assertEquals(false, preferences.launchAtLoginEnabled())
    }

    private class FakeLoginItemService(private val result: LoginItemState) : LoginItemService {
        override fun status(): LoginItemState = result
        override fun setEnabled(enabled: Boolean): LoginItemState = result
    }

    private class FakePreferences : DesktopAppPreferences {
        private var background = true
        private var launchAtLogin = false
        override fun backgroundModeEnabled(): Boolean = background
        override fun setBackgroundModeEnabled(enabled: Boolean) { background = enabled }
        override fun launchAtLoginEnabled(): Boolean = launchAtLogin
        override fun setLaunchAtLoginEnabled(enabled: Boolean) { launchAtLogin = enabled }
    }
}
