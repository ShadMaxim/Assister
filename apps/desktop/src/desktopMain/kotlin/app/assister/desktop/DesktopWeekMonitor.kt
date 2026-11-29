package app.assister.desktop

import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.usecase.CatchUpWeeksUseCase
import app.assister.domain.api.usecase.GetCurrentWeekUseCase
import java.awt.Desktop
import java.awt.Window
import java.awt.desktop.SystemSleepEvent
import java.awt.desktop.SystemSleepListener
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class DesktopWeekMonitor(
    private val clock: Clock,
    private val currentWeek: GetCurrentWeekUseCase,
    private val catchUpWeeks: CatchUpWeeksUseCase,
    private val io: CoroutineDispatcher,
) {
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    fun requestRefresh() {
        refreshRequests.trySend(Unit)
    }

    suspend fun run() {
        var lastCheckedWeek: WeekPeriod? = null
        var refreshRequested = false
        while (currentCoroutineContext().isActive) {
            val week = currentWeek()
            if (refreshRequested || week != lastCheckedWeek) {
                refreshRequests.tryReceive()
                lastCheckedWeek = if (refresh()) week else null
            }
            // Периодически сверяем настенные часы даже без системного уведомления.
            val wait = (week.closesAt - clock.now()).coerceIn(1.milliseconds, 1.minutes)
            refreshRequested = withTimeoutOrNull(wait) { refreshRequests.receive() } != null
        }
    }

    private suspend fun refresh(): Boolean = try {
        withContext(io) { catchUpWeeks() }
        true
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        System.err.println("Не удалось обработать границу недели. Проверка повторится.")
        error.printStackTrace()
        false
    }
}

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
