package app.assister.core.system.impl

import app.assister.core.platform.HostOs
import app.assister.core.system.GlobalHotKeyState
import app.assister.core.system.impl.macos.HotKeyMessage
import app.assister.core.system.impl.macos.MacGlobalHotKey
import app.assister.core.system.impl.macos.HelperProcess
import app.assister.core.system.GlobalHotKeyEvent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import app.assister.core.system.impl.macos.parseHotKeyMessage
import app.assister.core.system.impl.windows.WindowsGlobalHotKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

class MacGlobalHotKeyTest {
    @Test fun parsesProtocolFromCarbonHelper() {
        assertEquals(HotKeyMessage.Registered, parseHotKeyMessage("registered"))
        assertEquals(HotKeyMessage.Disabled, parseHotKeyMessage("disabled"))
        assertEquals(HotKeyMessage.Conflict, parseHotKeyMessage("conflict=-9878"))
        assertEquals(HotKeyMessage.Event(null), parseHotKeyMessage("event"))
        assertEquals(HotKeyMessage.Event(42), parseHotKeyMessage("event=42"))
        assertEquals(HotKeyMessage.Menu(200, 30), parseHotKeyMessage("menu=200,30"))
        assertEquals("register:-50", assertIs<HotKeyMessage.Failed>(parseHotKeyMessage("error=register:-50")).message)
        assertNull(parseHotKeyMessage("unexpected"))
    }

    @Test fun persistedSettingReleasesHotKeyWithoutStoppingMenuHelper() = runBlocking {
        val prefs = object : DesktopSystemPreferences {
            var saved = false
            override fun hotKeyEnabled() = saved
            override fun setHotKeyEnabled(enabled: Boolean) { saved = enabled }
            override fun backgroundModeEnabled() = true
            override fun setBackgroundModeEnabled(enabled: Boolean) = Unit
            override fun launchAtLoginEnabled() = false
            override fun setLaunchAtLoginEnabled(enabled: Boolean) = Unit
        }
        var starts = 0
        var launchedEnabled: Boolean? = null
        val hotKey = MacGlobalHotKey(prefs) { enabled ->
            starts++
            launchedEnabled = enabled
            val script = """
                printf 'disabled\n'
                while IFS= read -r line; do
                    case "${'$'}line" in
                        hotkey=on) printf 'registered\n' ;;
                        hotkey=off) printf 'disabled\nmenu=200,30\n' ;;
                    esac
                done
            """.trimIndent()
            HelperProcess(ProcessBuilder("/bin/sh", "-c", script).start())
        }
        try {
            hotKey.start()
            assertEquals(false, launchedEnabled)
            assertEquals(GlobalHotKeyState.Disabled, hotKey.state.value)
            hotKey.setEnabled(true)
            withTimeout(3_000) { hotKey.state.first { it == GlobalHotKeyState.Registered } }
            assertEquals(true, prefs.saved)
            hotKey.setEnabled(false)
            assertEquals(GlobalHotKeyState.Disabled, hotKey.state.value)
            assertEquals(false, prefs.saved)
            assertEquals(GlobalHotKeyEvent.MenuBarClicked(200, 30), withTimeout(3_000) { hotKey.events.first() })
            assertEquals(1, starts)
        } finally { hotKey.stop() }
    }

    @Test fun hotKeyImplementationFollowsHostOs() {
        assertIs<MacGlobalHotKey>(DesktopSystemBindings.globalHotKey(HostOs.MacOs))
        assertIs<WindowsGlobalHotKey>(DesktopSystemBindings.globalHotKey(HostOs.Windows))
        assertSame(UnsupportedGlobalHotKey, DesktopSystemBindings.globalHotKey(HostOs.Linux))
        assertEquals(GlobalHotKeyState.Unsupported, UnsupportedGlobalHotKey.state.value)
    }
}
