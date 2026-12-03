package app.assister.core.system.impl

import app.assister.core.platform.HostOs
import app.assister.core.system.GlobalHotKeyState
import app.assister.core.system.impl.macos.HotKeyMessage
import app.assister.core.system.impl.macos.MacGlobalHotKey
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
        assertEquals(HotKeyMessage.Conflict, parseHotKeyMessage("conflict=-9878"))
        assertEquals(HotKeyMessage.Event(null), parseHotKeyMessage("event"))
        assertEquals(HotKeyMessage.Event(42), parseHotKeyMessage("event=42"))
        assertEquals(HotKeyMessage.Menu(200, 30), parseHotKeyMessage("menu=200,30"))
        assertEquals("register:-50", assertIs<HotKeyMessage.Failed>(parseHotKeyMessage("error=register:-50")).message)
        assertNull(parseHotKeyMessage("unexpected"))
    }

    @Test fun hotKeyImplementationFollowsHostOs() {
        assertIs<MacGlobalHotKey>(DesktopSystemBindings.globalHotKey(HostOs.MacOs))
        assertIs<WindowsGlobalHotKey>(DesktopSystemBindings.globalHotKey(HostOs.Windows))
        assertSame(UnsupportedGlobalHotKey, DesktopSystemBindings.globalHotKey(HostOs.Linux))
        assertEquals(GlobalHotKeyState.Unsupported, UnsupportedGlobalHotKey.state.value)
    }
}
