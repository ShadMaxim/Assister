package app.assister.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.assister.core.ui.theme.AssisterPlatform
import app.assister.core.ui.theme.AssisterTheme
import app.assister.core.ui.theme.ShortcutLabels
import app.assister.core.platform.HostOs
import app.assister.core.system.GlobalHotKeyEvent
import app.assister.core.system.impl.macos.runMacLoginItemCommand
import app.assister.root.ui.RootContent
import app.assister.root.ui.QuickAddWindow
import app.assister.board.api.BoardUiState
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.extensions.compose.lifecycle.LifecycleController
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import dev.zacsweers.metro.createGraph
import javax.swing.SwingUtilities
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow

fun main() {
    System.getProperty("assister.loginItemCommand")?.let { command ->
        println(runMacLoginItemCommand(command))
        return
    }
    startApplication()
}

internal fun startApplication(onMonitorReady: (DesktopWeekMonitor) -> Unit = {}) {
    val graph = createGraph<DesktopAppGraph>()
    val firstLaunch = DesktopFirstLaunchState(graph.appDirectories)
    val showWelcome = firstLaunch.shouldShowWelcome()
    firstLaunch.adoptExistingProfileIfNeeded()
    val shortcuts = if (graph.hostOs == HostOs.Windows) ShortcutLabels.Windows else ShortcutLabels.MacOs
    val weekMonitor = DesktopWeekMonitor(graph.clock, graph.getCurrentWeek, graph.catchUpWeeks, graph.dispatchers.io)
    if (!showWelcome) initializeProfile(graph, weekMonitor, onMonitorReady)
    val lifecycle = LifecycleRegistry()
    val root = runOnUiThread {
        graph.rootComponentFactory(DefaultComponentContext(lifecycle = lifecycle))
    }
    var previousApplicationId: Int? = null
    val quickAddFocusRequest = MutableStateFlow(0)
    val menuBarClick = MutableStateFlow<MenuBarClick?>(null)
    val mainWindowVisible = MutableStateFlow(true)
    val onboardingComplete = MutableStateFlow(!showWelcome)
    val onboardingBusy = MutableStateFlow(false)
    val onboardingError = MutableStateFlow<String?>(null)
    val backgroundMode = graph.backgroundMode
    val globalHotKey = graph.globalHotKey
    Runtime.getRuntime().addShutdownHook(Thread(globalHotKey::stop, "assister-hotkey-shutdown"))

    application {
        val onboardingDone by onboardingComplete.collectAsState()
        val isOnboardingBusy by onboardingBusy.collectAsState()
        val currentOnboardingError by onboardingError.collectAsState()
        LaunchedEffect(onboardingDone, weekMonitor) { if (onboardingDone) weekMonitor.run() }
        if (!onboardingDone) {
            Window(
                onCloseRequest = ::exitApplication,
                title = "Assister",
                state = rememberWindowState(
                    width = app.assister.core.ui.theme.AssisterSizes.Desktop.welcomeWidth,
                    height = app.assister.core.ui.theme.AssisterSizes.Desktop.welcomeHeight,
                ),
            ) {
                AssisterTheme(platform = AssisterPlatform.Desktop, shortcuts = shortcuts) {
                    WelcomeScreen(
                        onContinue = { zone ->
                            onboardingBusy.value = true
                            onboardingError.value = null
                            kotlinx.coroutines.CoroutineScope(graph.dispatchers.io).launch {
                                runCatching { loadAccountTimeZone(graph, zone); initializeProfile(graph, weekMonitor, onMonitorReady, initializeTimeZone = false) }
                                    .onSuccess { firstLaunch.complete(); onboardingComplete.value = true }
                                    .onFailure { onboardingError.value = "Не удалось сохранить профиль: ${it.message ?: "неизвестная ошибка"}" }
                                onboardingBusy.value = false
                            }
                        }, error = currentOnboardingError, busy = isOnboardingBusy,
                    )
                }
            }
            return@application
        }
        val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
        val windowVisible by mainWindowVisible.collectAsState()
        LifecycleController(lifecycleRegistry = lifecycle, windowState = windowState)
        LaunchedEffect(globalHotKey) {
            globalHotKey.events.collect { event ->
                when (event) {
                    is GlobalHotKeyEvent.QuickAdd -> {
                        previousApplicationId = event.sourceProcessId
                        quickAddFocusRequest.value += 1
                        root.showQuickAdd(activeProjectId = null)
                    }
                    is GlobalHotKeyEvent.MenuBarClicked -> menuBarClick.value = MenuBarClick(event.x, event.y)
                }
            }
        }
        DisposableEffect(globalHotKey) {
            globalHotKey.start()
            onDispose(globalHotKey::stop)
        }
        // На macOS значок в строке меню показывает помощник сочетания, на Windows — системный трей.
        DisposableEffect(onboardingDone) {
            if (graph.hostOs != HostOs.Windows || !onboardingDone) return@DisposableEffect onDispose {}
            val tray = WindowsSystemTray(
                open = { mainWindowVisible.value = true; windowState.isMinimized = false },
                quickAdd = { mainWindowVisible.value = true; root.showQuickAdd(null) },
                settings = { mainWindowVisible.value = true; windowState.isMinimized = false; root.showSettings() },
                quit = ::exitApplication,
            )
            val installed = tray.install()
            if (!installed) backgroundMode.reportIconUnavailable()
            onDispose(tray::close)
        }
        Window(
            visible = windowVisible,
            onCloseRequest = {
                when (mainWindowCloseAction(backgroundMode.state.value.hidesWindowOnClose)) {
                    MainWindowCloseAction.Hide -> mainWindowVisible.value = false
                    MainWindowCloseAction.Exit -> exitApplication()
                }
            },
            state = windowState,
            title = "Assister",
        ) {
            DisposableEffect(window, weekMonitor) {
                val stopListening = listenForWeekRefresh(window, weekMonitor::requestRefresh)
                onDispose(stopListening)
            }
            AssisterTheme(platform = AssisterPlatform.Desktop, shortcuts = shortcuts) {
                RootContent(component = root, modifier = Modifier.fillMaxSize())
            }
        }
        val quickAdd by root.quickAdd.subscribeAsState()
        val focusRequest by quickAddFocusRequest.collectAsState()
        val menuClick by menuBarClick.collectAsState()
        val stack by root.stack.subscribeAsState()
        val board = (stack.items.first { it.instance is app.assister.root.api.RootComponent.Child.Board }.instance as app.assister.root.api.RootComponent.Child.Board).component
        val boardState by board.uiState.collectAsState()
        quickAdd.child?.instance?.let { component ->
            QuickAddWindow(component, focusRequest, root::dismissQuickAdd) {
                globalHotKey.restoreFocus(previousApplicationId)
                previousApplicationId = null
            }
        }
        menuClick?.let { click ->
            DesktopMenuBarWindow(
                click, boardState, shortcuts,
                onQuickAdd = { menuBarClick.value = null; root.showQuickAdd(null) },
                onVoice = { menuBarClick.value = null; mainWindowVisible.value = true; windowState.isMinimized = false; root.showVoice(null) },
                onOpen = { menuBarClick.value = null; mainWindowVisible.value = true; windowState.isMinimized = false },
                onSettings = { menuBarClick.value = null; mainWindowVisible.value = true; windowState.isMinimized = false; root.showSettings() },
                onQuit = ::exitApplication,
                onDismiss = { menuBarClick.value = null },
            )
        }
    }
}

/**
 * Переносит данные первого прототипа до первого чтения базы. Ошибка переноса не мешает
 * запуску: транзакция откатывается, файл прототипа не меняется, следующий запуск повторит перенос.
 */
private fun importPrototypeData(graph: DesktopAppGraph) {
    val prototypeFile = graph.appDirectories.prototypeFile ?: return
    runCatching { runBlocking { graph.prototypeImport.importIfNeeded(java.nio.file.Path.of(prototypeFile)) } }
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
private fun loadAccountTimeZone(graph: DesktopAppGraph, initialZone: kotlinx.datetime.TimeZone = kotlinx.datetime.TimeZone.currentSystemDefault()) {
    runCatching { runBlocking { graph.loadAccountTimeZone(initialZone) } }
        .onSuccess { settings -> println("Пояс аккаунта: ${settings.current}" + (settings.pending?.let { " → $it с ${settings.pendingFrom}" } ?: "")) }
        .onFailure { error ->
            System.err.println("Не удалось загрузить пояс аккаунта, используется пояс системы")
            error.printStackTrace()
        }
}

private fun initializeProfile(graph: DesktopAppGraph, weekMonitor: DesktopWeekMonitor, onMonitorReady: (DesktopWeekMonitor) -> Unit, initializeTimeZone: Boolean = true) {
    importPrototypeData(graph)
    rebuildSearchIndex(graph)
    if (initializeTimeZone) loadAccountTimeZone(graph)
    catchUpWeeks(graph)
    onMonitorReady(weekMonitor)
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
