package app.assister.core.coroutines

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/**
 * Диспетчеры приложения. Код получает их через DI, а не обращается к [Dispatchers]
 * напрямую, чтобы тесты могли подставить свои.
 */
interface AppDispatchers {
    val main: CoroutineDispatcher
    val mainImmediate: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
    /** Задачи Store профиля должны завершиться до закрытия его базы. */
    val profileJob: Job? get() = null
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultAppDispatchers : AppDispatchers {
    override val main: CoroutineDispatcher get() = Dispatchers.Main
    override val mainImmediate: CoroutineDispatcher get() = Dispatchers.Main.immediate
    override val io: CoroutineDispatcher get() = Dispatchers.IO
    override val default: CoroutineDispatcher get() = Dispatchers.Default
    override val profileJob: Job = SupervisorJob()
}
