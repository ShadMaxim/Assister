package app.assister.core.startup

import dev.zacsweers.metro.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Итог шага запуска для лога. */
sealed interface StartupResult {
    val step: String

    data class Completed(override val step: String, val summary: String) : StartupResult

    data class Failed(override val step: String, val error: Throwable) : StartupResult
}

/**
 * Готовит профиль при запуске на всех платформах: основные шаги выполняются по порядку, фоновые
 * запускаются после них. Ошибка шага не останавливает остальные — шаг повторится при следующем запуске.
 */
@Inject
class AppStartup(private val steps: Set<StartupStep>) {
    /**
     * Возвращается после основных шагов, фоновые продолжаются в [backgroundScope].
     * [report] получает итог каждого шага, в том числе из фона.
     */
    suspend fun run(backgroundScope: CoroutineScope, report: (StartupResult) -> Unit) {
        val (background, foreground) = steps.sortedBy { it.order }.partition { it.runsInBackground }
        foreground.forEach { report(runStep(it)) }
        if (background.isNotEmpty()) {
            backgroundScope.launch {
                background.filterNot { it.ongoing }.forEach { report(runStep(it)) }
                background.filter { it.ongoing }.forEach { step ->
                    launch { report(runStep(step)) }
                }
            }
        }
    }

    private suspend fun runStep(step: StartupStep): StartupResult = try {
        StartupResult.Completed(step.name, step.run())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        StartupResult.Failed(step.name, e)
    }
}
