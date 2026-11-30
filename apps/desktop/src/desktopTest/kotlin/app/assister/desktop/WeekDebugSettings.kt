package app.assister.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/**
 * Отладочные часы и пояс аккаунта, сохраняемые в профиле (`debug-settings.properties`).
 * Хранится сдвиг от реального времени, поэтому после перезапуска отсчёт продолжается с того же места.
 */
internal class WeekDebugSettings(private val file: Path, private val system: Clock = Clock.System) : Clock {
    @Volatile var offset: Duration = Duration.ZERO
        private set
    @Volatile var zoneId: String? = null
        private set

    init {
        if (Files.exists(file)) {
            val properties = Properties().apply { Files.newInputStream(file).use(::load) }
            offset = properties.getProperty(OFFSET)?.toLongOrNull()?.milliseconds ?: Duration.ZERO
            zoneId = properties.getProperty(ZONE)?.takeIf { it.isNotBlank() && runCatching { TimeZone.of(it) }.isSuccess }
        }
    }

    override fun now(): Instant = system.now() + offset

    fun zone(): TimeZone? = zoneId?.let(TimeZone::of)

    fun setTime(value: Instant) { offset = value - system.now(); save() }

    fun resetTime() { offset = Duration.ZERO; save() }

    fun setZone(id: String?) { zoneId = id; save() }

    private fun save() {
        val properties = Properties()
        properties.setProperty(OFFSET, offset.inWholeMilliseconds.toString())
        zoneId?.let { properties.setProperty(ZONE, it) }
        Files.createDirectories(file.parent)
        Files.newOutputStream(file).use { properties.store(it, "Assister week debug") }
    }

    companion object {
        const val FILE_NAME = "debug-settings.properties"
        private const val OFFSET = "offsetMillis"
        private const val ZONE = "zone"
    }
}
