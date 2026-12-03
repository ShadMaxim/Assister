package app.assister.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class MacGlobalHotKeyTest {
    @Test fun quickAddShortcutUsesWindowsModifiersOnlyOnWindows() {
        assertEquals("Win+Alt+N", desktopQuickAddShortcut("Windows 11"))
        assertEquals("⌥⌘N", desktopQuickAddShortcut("Mac OS X"))
    }

    @Test fun parsesProtocolFromCarbonHelper() {
        assertEquals(HotKeyMessage.Registered, parseHotKeyMessage("registered"))
        assertEquals(HotKeyMessage.Conflict, parseHotKeyMessage("conflict=-9878"))
        assertEquals(HotKeyMessage.Event(null), parseHotKeyMessage("event"))
        assertEquals(HotKeyMessage.Event(42), parseHotKeyMessage("event=42"))
        assertEquals(HotKeyMessage.Menu(200, 30), parseHotKeyMessage("menu=200,30"))
        assertEquals("register:-50", assertIs<HotKeyMessage.Failed>(parseHotKeyMessage("error=register:-50")).message)
        assertNull(parseHotKeyMessage("unexpected"))
    }
}
