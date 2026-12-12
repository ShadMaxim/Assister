package app.assister.desktop

import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon

internal class WindowsSystemTray(
    private val open: () -> Unit,
    private val quickAdd: () -> Unit,
    private val settings: () -> Unit,
    private val quit: () -> Unit,
) : AutoCloseable {
    private var trayIcon: TrayIcon? = null

    fun install(): Boolean {
        if (!SystemTray.isSupported()) return false
        val menu = PopupMenu().apply {
            add(MenuItem("Открыть $APP_NAME").apply { addActionListener { open() } })
            add(MenuItem("Быстро добавить…").apply { addActionListener { quickAdd() } })
            add(MenuItem("Настройки…").apply { addActionListener { settings() } })
            addSeparator()
            add(MenuItem("Завершить").apply { addActionListener { quit() } })
        }
        val icon = TrayIcon(AppIcon.trayImage(), APP_NAME, menu).apply { isImageAutoSize = true }
        return runCatching { SystemTray.getSystemTray().add(icon); trayIcon = icon; true }.getOrDefault(false)
    }

    override fun close() {
        trayIcon?.let(SystemTray.getSystemTray()::remove)
        trayIcon = null
    }
}
