package app.assister.android

import android.app.Application
import android.util.Log
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

/** Владеет графом на время жизни процесса: Activity пересоздаётся, база и синглтоны остаются. */
class AssisterApplication : Application() {
    lateinit var graph: AndroidAppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = createGraphFactory<AndroidAppGraph.Factory>().create(this)
        initializeProfile(graph)
    }

    /**
     * Пояс аккаунта и поисковый индекс загружаются вне UI-потока. Ошибка не мешает работе:
     * до следующего запуска действует пояс устройства, индекс перестроится при следующем запуске.
     */
    private fun initializeProfile(graph: AndroidAppGraph) {
        // Область живёт столько же, сколько процесс, поэтому отменять её некому.
        CoroutineScope(SupervisorJob() + graph.dispatchers.io).launch {
            runCatching { graph.loadAccountTimeZone(TimeZone.currentSystemDefault()) }
                .onFailure { Log.e(TAG, "Не удалось загрузить пояс аккаунта, используется пояс устройства", it) }
            runCatching { graph.searchIndexer.rebuildIfNeeded() }
                .onFailure { Log.e(TAG, "Не удалось перестроить поисковый индекс", it) }
        }
    }

    private companion object {
        const val TAG = "Assister"
    }
}
