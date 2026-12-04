package app.assister.settings.impl

import app.assister.core.system.BackgroundModeState
import app.assister.core.system.GlobalHotKeyState
import app.assister.core.system.LoginItemStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SystemIntegrationLabelsTest {
    @Test fun labelsDescribeSystemStateInSettings() {
        assertEquals("Проверяем…", LoginItemStatus.Checking.settingsLabel())
        assertEquals("требует подтверждения системы", LoginItemStatus.RequiresApproval.settingsLabel())
        assertEquals("ошибка: denied", LoginItemStatus.Failed("denied").settingsLabel())
        assertEquals("занято другим приложением", GlobalHotKeyState.Conflict.settingsLabel())
        assertEquals("недоступно на этой платформе", GlobalHotKeyState.Unsupported.settingsLabel())
    }

    @Test fun backgroundDetailWarnsWhenTrayIconIsUnavailable() {
        assertEquals("Фоновый режим скрывает окно и оставляет значок Assister.", backgroundModeDetail(BackgroundModeState(enabled = true)))
        assertTrue(backgroundModeDetail(BackgroundModeState(enabled = true, iconAvailable = false)).contains("трей недоступен"))
    }
}
