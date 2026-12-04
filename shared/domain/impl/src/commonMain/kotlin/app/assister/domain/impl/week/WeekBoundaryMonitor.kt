package app.assister.domain.impl.week

import app.assister.core.coroutines.AppDispatchers
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.usecase.CatchUpWeeksUseCase
import app.assister.domain.api.usecase.GetCurrentWeekUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Закрывает недели на границе, пока приложение открыто. Ждёт до ближайшей границы, но не дольше
 * минуты, чтобы заметить перевод часов. [requestRefresh] проверяет сразу — его вызывают при фокусе
 * окна, пробуждении системы или возврате в приложение. Ошибка закрытия не останавливает монитор.
 */
@SingleIn(AppScope::class)
@Inject
class WeekBoundaryMonitor(
    private val clock: Clock,
    private val currentWeek: GetCurrentWeekUseCase,
    private val catchUpWeeks: CatchUpWeeksUseCase,
    private val dispatchers: AppDispatchers,
) {
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    fun requestRefresh() {
        refreshRequests.trySend(Unit)
    }

    /** Работает до отмены; первая проверка — сразу. [onError] получает сбой закрытия, проверка повторится. */
    suspend fun run(onError: (Throwable) -> Unit = {}) {
        var lastCheckedWeek: WeekPeriod? = null
        var refreshRequested = false
        while (currentCoroutineContext().isActive) {
            val week = currentWeek()
            if (refreshRequested || week != lastCheckedWeek) {
                refreshRequests.tryReceive()
                lastCheckedWeek = if (refresh(onError)) week else null
            }
            // Периодически сверяем настенные часы даже без системного уведомления.
            val wait = (week.closesAt - clock.now()).coerceIn(1.milliseconds, 1.minutes)
            refreshRequested = withTimeoutOrNull(wait) { refreshRequests.receive() } != null
        }
    }

    private suspend fun refresh(onError: (Throwable) -> Unit): Boolean = try {
        withContext(dispatchers.io) { catchUpWeeks() }
        true
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        onError(error)
        false
    }
}
