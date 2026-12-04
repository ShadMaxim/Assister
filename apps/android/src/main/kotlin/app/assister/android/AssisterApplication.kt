package app.assister.android

import android.app.Application
import android.util.Log
import app.assister.core.startup.StartupResult
import dev.zacsweers.metro.createGraphFactory
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Владеет графом на время жизни процесса: Activity пересоздаётся, база и синглтоны остаются. */
class AssisterApplication : Application() {
    lateinit var graph: AndroidAppGraph
        private set

    internal lateinit var firstLaunch: AndroidFirstLaunchState
        private set

    // Область живёт столько же, сколько процесс, поэтому отменять её некому.
    private val scope by lazy { CoroutineScope(SupervisorJob() + graph.dispatchers.io) }
    private val profilePreparing = AtomicBoolean(false)
    private val mutableProfileReady = MutableStateFlow(false)

    /** Основные шаги запуска выполнены: пояс загружен, пропущенные недели закрыты. */
    val profileReady: StateFlow<Boolean> = mutableProfileReady.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        graph = createGraphFactory<AndroidAppGraph.Factory>().create(this)
        firstLaunch = AndroidFirstLaunchState(this, graph.appDirectories)
        // При первом запуске профиль готовится после онбординга, чтобы не записать пояс устройства раньше выбранного.
        if (!firstLaunch.shouldShowWelcome()) prepareProfile()
    }

    /** Запускает подготовку профиля один раз за процесс. Ошибка шага не мешает работе: шаг повторится при следующем запуске. */
    fun prepareProfile() {
        if (!profilePreparing.compareAndSet(false, true)) return
        scope.launch {
            graph.appStartup.run(scope, ::logStartup)
            mutableProfileReady.value = true
        }
    }

    private fun logStartup(result: StartupResult) {
        when (result) {
            is StartupResult.Completed -> Log.i(TAG, "${result.step}: ${result.summary}")
            is StartupResult.Failed -> Log.e(TAG, "${result.step}: не удалось, шаг повторится при следующем запуске", result.error)
        }
    }

    internal companion object {
        const val TAG = "Assister"
    }
}
