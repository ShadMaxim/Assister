package app.assister.core.time

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlin.time.Clock
import kotlinx.datetime.TimeZone

/**
 * Часовой пояс аккаунта. Граница недели считается по нему, а не по поясу устройства.
 * Пока аккаунтов нет, используется пояс системы.
 */
fun interface AccountTimeZoneProvider {
    fun current(): TimeZone
}

@ContributesBinding(AppScope::class)
class SystemAccountTimeZoneProvider : AccountTimeZoneProvider {
    override fun current(): TimeZone = TimeBindings.debugTimeZone?.invoke() ?: TimeZone.currentSystemDefault()
}

/** Источник текущего времени. Домен получает [Clock] через DI, тесты подставляют свой. */
@BindingContainer
@ContributesTo(AppScope::class)
object TimeBindings {
    @Provides
    fun clock(): Clock = object : Clock {
        override fun now() = (debugClock ?: Clock.System).now()
    }

    /** Устанавливается только отдельной отладочной точкой входа до создания графа. */
    var debugClock: Clock? = null

    /** Пояс аккаунта для отладочной точки входа; `null` — пояс системы. */
    var debugTimeZone: (() -> TimeZone?)? = null
}
