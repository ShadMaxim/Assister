package app.assister.domain.impl.startup

import app.assister.core.startup.StartupOrder
import app.assister.core.startup.StartupStep
import app.assister.domain.api.usecase.CatchUpWeeksUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet

/**
 * Закрывает пропущенные недели до показа доски. Каждая неделя закрывается своей транзакцией,
 * поэтому после сбоя следующий запуск продолжит с первой незакрытой.
 */
@ContributesIntoSet(AppScope::class)
class CatchUpWeeksStep(private val catchUpWeeks: CatchUpWeeksUseCase) : StartupStep {
    override val name = "Закрытие недель"
    override val order = StartupOrder.CATCH_UP_WEEKS

    override suspend fun run(): String = "закрыто ${catchUpWeeks().size}"
}
