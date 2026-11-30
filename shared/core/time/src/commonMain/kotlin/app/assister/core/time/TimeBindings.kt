package app.assister.core.time

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/**
 * Пояс аккаунта: действующий [current] и запланированная смена на [pending] с момента [pendingFrom]
 * (граница недели по старому поясу). Без смены [pending] и [pendingFrom] равны `null`.
 */
data class AccountTimeZoneSettings(
    val current: TimeZone,
    val pending: TimeZone? = null,
    val pendingFrom: Instant? = null,
) {
    /** Пояс, действующий в момент [instant]. */
    fun zoneAt(instant: Instant): TimeZone =
        if (pending != null && pendingFrom != null && instant >= pendingFrom) pending else current
}

/**
 * Часовой пояс аккаунта. Граница недели считается по нему, а не по поясу устройства.
 * [current] — пояс, действующий сейчас; [settings] — вместе с запланированной сменой.
 */
fun interface AccountTimeZoneProvider {
    fun current(): TimeZone
    fun settings(): AccountTimeZoneSettings = AccountTimeZoneSettings(current())
}

/** Пояс системы: используется, пока сохранённый пояс аккаунта не загружен. */
class SystemAccountTimeZoneProvider : AccountTimeZoneProvider {
    override fun current(): TimeZone = TimeBindings.debugTimeZone?.invoke() ?: TimeZone.currentSystemDefault()
}

/**
 * Сохранённый пояс аккаунта в памяти. Загружается из профиля при запуске и обновляется при смене;
 * до загрузки действует пояс системы. Отладочный [TimeBindings.debugTimeZone] перекрывает его.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
class StoredAccountTimeZoneProvider(private val clock: Clock) : AccountTimeZoneProvider {
    @Volatile private var stored: AccountTimeZoneSettings? = null

    fun update(settings: AccountTimeZoneSettings) { stored = settings }

    override fun settings(): AccountTimeZoneSettings =
        TimeBindings.debugTimeZone?.invoke()?.let(::AccountTimeZoneSettings)
            ?: stored ?: AccountTimeZoneSettings(TimeZone.currentSystemDefault())

    override fun current(): TimeZone = settings().zoneAt(clock.now())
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

    /** Пояс аккаунта для отладочной точки входа; `null` — сохранённый пояс аккаунта. */
    var debugTimeZone: (() -> TimeZone?)? = null
}
