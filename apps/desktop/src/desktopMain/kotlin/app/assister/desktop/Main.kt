package app.assister.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.assister.core.ui.theme.AssisterPlatform
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.ui.RootContent
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.extensions.compose.lifecycle.LifecycleController
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import dev.zacsweers.metro.createGraph
import javax.swing.SwingUtilities
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

fun main() = startApplication()

internal fun startApplication(onMonitorReady: (DesktopWeekMonitor) -> Unit = {}) {
    val graph = createGraph<DesktopAppGraph>()
    importPrototypeData(graph)
    rebuildSearchIndex(graph)
    loadAccountTimeZone(graph)
    catchUpWeeks(graph)
    val weekMonitor = DesktopWeekMonitor(graph.clock, graph.getCurrentWeek, graph.catchUpWeeks, graph.dispatchers.io)
    onMonitorReady(weekMonitor)
    val lifecycle = LifecycleRegistry()
    val root = runOnUiThread {
        graph.rootComponentFactory(DefaultComponentContext(lifecycle = lifecycle))
    }

    application {
        LaunchedEffect(weekMonitor) { weekMonitor.run() }
        val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
        LifecycleController(lifecycleRegistry = lifecycle, windowState = windowState)
        Window(onCloseRequest = ::exitApplication, state = windowState, title = "Assister") {
            DisposableEffect(window, weekMonitor) {
                val stopListening = listenForWeekRefresh(window, weekMonitor::requestRefresh)
                onDispose(stopListening)
            }
            AssisterTheme(platform = AssisterPlatform.Desktop) {
                RootContent(component = root, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * Переносит данные первого прототипа до первого чтения базы. Ошибка переноса не мешает
 * запуску: транзакция откатывается, файл прототипа не меняется, следующий запуск повторит перенос.
 */
private fun importPrototypeData(graph: DesktopAppGraph) {
    runCatching { runBlocking { graph.prototypeImport.importIfNeeded() } }
        .onSuccess { result -> println("Перенос данных прототипа: $result") }
        .onFailure { error ->
            System.err.println("Перенос данных прототипа не удался, он повторится при следующем запуске")
            error.printStackTrace()
        }
}

/** Перестраивает поисковый индекс в фоне; ошибка не мешает работе, следующий запуск повторит перестройку. */
private fun rebuildSearchIndex(graph: DesktopAppGraph) {
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + graph.dispatchers.io).launch {
        runCatching { graph.searchIndexer.rebuildIfNeeded() }
            .onSuccess { rebuilt -> if (rebuilt) println("Поисковый индекс перестроен") }
            .onFailure { error ->
                System.err.println("Не удалось перестроить поисковый индекс")
                error.printStackTrace()
            }
    }
}

/**
 * Загружает пояс аккаунта до расчёта недель; при первом запуске сохраняет пояс устройства.
 * При ошибке до следующего запуска действует пояс системы.
 */
private fun loadAccountTimeZone(graph: DesktopAppGraph) {
    runCatching { runBlocking { graph.loadAccountTimeZone() } }
        .onSuccess { settings -> println("Пояс аккаунта: ${settings.current}" + (settings.pending?.let { " → $it с ${settings.pendingFrom}" } ?: "")) }
        .onFailure { error ->
            System.err.println("Не удалось загрузить пояс аккаунта, используется пояс системы")
            error.printStackTrace()
        }
}

/**
 * Закрывает пропущенные недели до показа доски. Ошибка не мешает запуску: каждая неделя
 * закрывается своей транзакцией, следующий запуск продолжит с первой незакрытой.
 */
private fun catchUpWeeks(graph: DesktopAppGraph) {
    runCatching { runBlocking { graph.catchUpWeeks() } }
        .onSuccess { closed -> println("Закрыто недель при запуске: ${closed.size}") }
        .onFailure { error ->
            System.err.println("Закрытие пропущенных недель не удалось, оно повторится при следующем запуске")
            error.printStackTrace()
        }
}

/** Компоненты Decompose создаются на главном потоке Swing. */
private fun <T> runOnUiThread(block: () -> T): T {
    if (SwingUtilities.isEventDispatchThread()) return block()
    var result: Result<T>? = null
    SwingUtilities.invokeAndWait { result = runCatching(block) }
    return requireNotNull(result).getOrThrow()
}
