package app.assister.desktop

import app.assister.core.time.TimeBindings
import app.assister.domain.impl.week.WeekCalendar
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.nio.file.Files
import javax.swing.JButton
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingUtilities
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

private class DebugClock : Clock {
    @Volatile private var base = Clock.System.now()
    @Volatile private var started = System.nanoTime()

    override fun now(): Instant = base + (System.nanoTime() - started).toDouble().div(1_000_000_000).seconds

    fun set(value: Instant) {
        base = value
        started = System.nanoTime()
    }
}

fun main() {
    val profile = Files.createTempDirectory("assister-week-debug-")
    System.setProperty("user.home", profile.toString())
    val clock = DebugClock()
    TimeBindings.debugClock = clock
    println("Отладочный профиль: $profile")
    startApplication { monitor ->
        SwingUtilities.invokeLater {
            val frame = JFrame("Отладка недели")
            val status = JLabel()
            fun update() {
                status.text = "Время: ${clock.now()} · пояс: ${TimeZone.currentSystemDefault()}"
                monitor.requestRefresh()
            }
            fun boundary() = WeekCalendar.periodAt(clock.now(), TimeZone.currentSystemDefault()).closesAt
            val buttons = JPanel(FlowLayout()).apply {
                add(JButton("Воскресенье 23:59:50").apply {
                    addActionListener { clock.set(boundary() - 10.seconds); update() }
                })
                add(JButton("Следующая граница").apply {
                    addActionListener { clock.set(boundary()); update() }
                })
                add(JButton("Пропустить 3 недели (3 закрытия)").apply {
                    addActionListener { clock.set(boundary() + (14 * 24 * 60 * 60).seconds); update() }
                })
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
