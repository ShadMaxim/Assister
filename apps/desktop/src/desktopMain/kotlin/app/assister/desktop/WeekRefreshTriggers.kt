package app.assister.desktop

import java.awt.Desktop
import java.awt.Window
import java.awt.desktop.SystemSleepEvent
import java.awt.desktop.SystemSleepListener
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

/** Просит монитор границы недели проверить её сразу: при фокусе окна и пробуждении системы. */
internal fun listenForWeekRefresh(window: Window, requestRefresh: () -> Unit): () -> Unit {
    val focusListener = object : WindowAdapter() {
        override fun windowGainedFocus(event: WindowEvent) = requestRefresh()
    }
    val sleepListener = object : SystemSleepListener {
        override fun systemAboutToSleep(event: SystemSleepEvent) = Unit
        override fun systemAwoke(event: SystemSleepEvent) = requestRefresh()
    }
    val desktop = if (Desktop.isDesktopSupported()) {
        Desktop.getDesktop().takeIf { it.isSupported(Desktop.Action.APP_EVENT_SYSTEM_SLEEP) }
    } else {
        null
    }
    window.addWindowFocusListener(focusListener)
    desktop?.addAppEventListener(sleepListener)
    return {
        desktop?.removeAppEventListener(sleepListener)
        window.removeWindowFocusListener(focusListener)
    }
}
