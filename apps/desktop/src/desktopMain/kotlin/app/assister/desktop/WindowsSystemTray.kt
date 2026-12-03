package app.assister.desktop

import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage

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
            add(MenuItem("Открыть Assister").apply { addActionListener { open() } })
            add(MenuItem("Быстро добавить…").apply { addActionListener { quickAdd() } })
            add(MenuItem("Настройки…").apply { addActionListener { settings() } })
            addSeparator()
            add(MenuItem("Завершить").apply { addActionListener { quit() } })
        }
        val icon = TrayIcon(createTrayImage(), "Assister", menu).apply { isImageAutoSize = true }
        return runCatching { SystemTray.getSystemTray().add(icon); trayIcon = icon; true }.getOrDefault(false)
    }

    override fun close() {
        trayIcon?.let(SystemTray.getSystemTray()::remove)
        trayIcon = null
    }

    private fun createTrayImage(): BufferedImage = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB).apply {
        val graphics = createGraphics()
        try {
            graphics.color = java.awt.Color(0x5C, 0x73, 0xF5)
            graphics.fillRoundRect(1, 1, 14, 14, 5, 5)
            graphics.color = java.awt.Color.WHITE
            graphics.font = java.awt.Font("SansSerif", java.awt.Font.BOLD, 10)
            graphics.drawString("A", 4, 12)
        } finally { graphics.dispose() }
    }
}
