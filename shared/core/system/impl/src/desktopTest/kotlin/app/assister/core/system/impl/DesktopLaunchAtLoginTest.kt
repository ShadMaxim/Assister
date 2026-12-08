package app.assister.core.system.impl

import app.assister.core.system.LaunchAtLoginState
import app.assister.core.system.LoginItemStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest

class DesktopLaunchAtLoginTest {
    @Test fun startsWithSavedChoiceAndCheckingStatus() {
        val launchAtLogin = DesktopLaunchAtLogin(FakePreferences(launchAtLogin = true), FakeLoginItemService(LoginItemStatus.Enabled), Dispatchers.Unconfined)
        assertEquals(LaunchAtLoginState(enabled = true, status = LoginItemStatus.Checking), launchAtLogin.state.value)
    }

    @Test fun refreshReadsSystemStatus() = runTest {
        val launchAtLogin = DesktopLaunchAtLogin(FakePreferences(), FakeLoginItemService(LoginItemStatus.Unavailable), Dispatchers.Unconfined)
        launchAtLogin.refresh()
        assertEquals(LaunchAtLoginState(enabled = false, status = LoginItemStatus.Unavailable), launchAtLogin.state.value)
    }

    @Test fun keepsPreferenceOnFailureAndPersistsAcceptedChoice() = runTest {
        val preferences = FakePreferences()
        val approval = DesktopLaunchAtLogin(preferences, FakeLoginItemService(LoginItemStatus.RequiresApproval), Dispatchers.Unconfined)
        approval.setEnabled(true)
        assertEquals(LaunchAtLoginState(enabled = true, status = LoginItemStatus.RequiresApproval), approval.state.value)
        assertEquals(true, preferences.launchAtLoginEnabled())

        val failed = DesktopLaunchAtLogin(preferences, FakeLoginItemService(LoginItemStatus.Failed("denied")), Dispatchers.Unconfined)
        failed.setEnabled(false)
        assertIs<LoginItemStatus.Failed>(failed.state.value.status)
        assertEquals(true, preferences.launchAtLoginEnabled())

        val disabled = DesktopLaunchAtLogin(preferences, FakeLoginItemService(LoginItemStatus.Disabled), Dispatchers.Unconfined)
        disabled.setEnabled(false)
        assertEquals(false, preferences.launchAtLoginEnabled())
    }

    @Test fun systemErrorBecomesFailedStatus() = runTest {
        val broken = object : LoginItemService {
            override fun status(): LoginItemStatus = error("Мост автозапуска не включён в пакет Assister.app")
            override fun setEnabled(enabled: Boolean): LoginItemStatus = error("unused")
        }
        val launchAtLogin = DesktopLaunchAtLogin(FakePreferences(), broken, Dispatchers.Unconfined)
        launchAtLogin.refresh()
        assertEquals(LoginItemStatus.Failed("Мост автозапуска не включён в пакет Assister.app"), launchAtLogin.state.value.status)
    }

    @Test fun backgroundModePersistsChoiceAndStopsHidingWithoutIcon() {
        val preferences = FakePreferences()
        val backgroundMode = DesktopBackgroundMode(preferences)
        assertEquals(true, backgroundMode.state.value.hidesWindowOnClose)
        backgroundMode.setEnabled(false)
        assertEquals(false, preferences.backgroundModeEnabled())
        assertEquals(false, backgroundMode.state.value.hidesWindowOnClose)
        backgroundMode.setEnabled(true)
        backgroundMode.reportIconUnavailable()
        assertEquals(false, backgroundMode.state.value.hidesWindowOnClose)
    }

    private class FakeLoginItemService(private val result: LoginItemStatus) : LoginItemService {
        override fun status(): LoginItemStatus = result
        override fun setEnabled(enabled: Boolean): LoginItemStatus = result
    }

    private class FakePreferences(private var launchAtLogin: Boolean = false) : DesktopSystemPreferences {
        private var background = true
        override fun hotKeyEnabled(): Boolean = true
        override fun setHotKeyEnabled(enabled: Boolean) = Unit
        override fun backgroundModeEnabled(): Boolean = background
        override fun setBackgroundModeEnabled(enabled: Boolean) { background = enabled }
        override fun launchAtLoginEnabled(): Boolean = launchAtLogin
        override fun setLaunchAtLoginEnabled(enabled: Boolean) { launchAtLogin = enabled }
    }
}
