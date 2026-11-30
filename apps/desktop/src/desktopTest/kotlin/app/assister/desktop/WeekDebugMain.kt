package app.assister.desktop

import app.assister.core.time.TimeBindings
import app.assister.domain.impl.week.WeekCalendar
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingUtilities
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.TimeZone

private const val SYSTEM_ZONE = "Системный"
private val ZONES = listOf(SYSTEM_ZONE, "UTC", "Europe/Minsk", "America/Los_Angeles", "Asia/Tokyo")

fun main() {
    val profile = System.getProperty("assister.debugProfile")?.let { Path.of(it).also(Files::createDirectories) }
        ?: Files.createTempDirectory("assister-week-debug-")
    System.setProperty("user.home", profile.toString())
    val settings = WeekDebugSettings(profile.resolve(WeekDebugSettings.FILE_NAME))
    TimeBindings.debugClock = settings
    TimeBindings.debugTimeZone = { settings.zone() }
    println("Отладочный профиль: $profile")
    println("Отладочное время: ${settings.now()} · пояс: ${settings.zoneId ?: "системный"}")
    startApplication { monitor ->
        SwingUtilities.invokeLater {
            val frame = JFrame("Отладка недели")
            val status = JLabel()
            fun zone() = settings.zone() ?: TimeZone.currentSystemDefault()
            fun update() {
                status.text = "Время: ${settings.now()} · пояс аккаунта: ${zone()}"
                monitor.requestRefresh()
            }
            fun boundary() = WeekCalendar.periodAt(settings.now(), zone()).closesAt
            val zones = JComboBox(ZONES.toTypedArray()).apply {
                selectedItem = settings.zoneId ?: SYSTEM_ZONE
                addActionListener {
                    settings.setZone((selectedItem as String).takeUnless { it == SYSTEM_ZONE })
                    update()
                }
            }
            val buttons = JPanel(FlowLayout()).apply {
                add(JButton("Воскресенье 23:59:50").apply {
                    addActionListener { settings.setTime(boundary() - 10.seconds); update() }
                })
                add(JButton("Следующая граница").apply {
                    addActionListener { settings.setTime(boundary()); update() }
                })
                add(JButton("Пропустить 3 недели (3 закрытия)").apply {
                    addActionListener { settings.setTime(boundary() + (14 * 24 * 60 * 60).seconds); update() }
                })
                add(JButton("Сбросить к реальному времени").apply {
                    addActionListener { settings.resetTime(); update() }
                })
                add(JLabel("Пояс:"))
                add(zones)
            }
            frame.layout = BorderLayout()
            frame.add(status, BorderLayout.NORTH)
            frame.add(buttons, BorderLayout.CENTER)
            frame.pack()
            frame.defaultCloseOperation = JFrame.DISPOSE_ON_CLOSE
            frame.isVisible = true
            update()
        }
    }
}
