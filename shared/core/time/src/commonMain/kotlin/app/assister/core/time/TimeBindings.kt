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
    override fun current(): TimeZone = TimeZone.currentSystemDefault()
}

/** Источник текущего времени. Домен получает [Clock] через DI, тесты подставляют свой. */
@BindingContainer
@ContributesTo(AppScope::class)
object TimeBindings {
    @Provides
    fun clock(): Clock = Clock.System
}
