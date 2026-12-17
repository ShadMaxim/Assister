package app.assister.desktop

import app.assister.settings.api.messageForUser
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.ui.theme.AssisterTheme
import app.assister.core.ui.theme.ShortcutLabels
import app.assister.core.platform.HostOs
import app.assister.core.platform.impl.DesktopPlatformBindings
import app.assister.core.system.GlobalHotKeyEvent
import app.assister.core.system.ReminderOwner
import app.assister.core.system.impl.setDesktopReminderAuthorization
import app.assister.core.auth.AccountStatus
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import app.assister.core.system.impl.macos.runMacLoginItemCommand
import app.assister.root.api.RootLayout
import app.assister.quickadd.ui.desktop.QuickAddWindow
import app.assister.board.api.BoardUiState
import app.assister.core.startup.StartupResult
import app.assister.domain.impl.week.WeekBoundaryMonitor
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.extensions.compose.lifecycle.LifecycleController
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import dev.zacsweers.metro.createGraphFactory
import app.assister.core.database.DatabaseProfile
import app.assister.core.auth.removeDeletedProfile
import app.assister.core.auth.AccountProfileSwitcher
import app.assister.core.auth.AccountSessionCoordinator
import app.assister.core.auth.AssisterAuthConfig
import app.assister.core.auth.AuthTransport
import app.assister.core.auth.HttpsAuthTransport
import app.assister.core.auth.MacProtectedSessionStore
import app.assister.core.auth.ProtectedSessionStore
import app.assister.core.auth.ScopedAccountController
import app.assister.core.auth.SignOutScope
import app.assister.core.auth.SupabasePasswordAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Job
import javax.swing.SwingUtilities
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

fun main() {
    System.getProperty("assister.loginItemCommand")?.let { command ->
        println(runMacLoginItemCommand(command))
        return
    }
    val store = if (DesktopPlatformBindings.hostOs() == HostOs.MacOs) MacProtectedSessionStore() else null
    startApplication(sessionStore = store)
}

internal fun startApplication(
    onProfileHostReady: (DesktopProfileHost) -> Unit = {},
    onExitReady: (() -> Unit) -> Unit = {},
    sessionStore: ProtectedSessionStore? = null,
    authTransport: AuthTransport? = null,
    onAccountCoordinatorReady: (AccountSessionCoordinator) -> Unit = {},
    onMonitorReady: (WeekBoundaryMonitor) -> Unit = {},
) {
    AppIcon.installTaskbarIcon()
    lateinit var host: DesktopProfileHost
    val accountScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val auth = SupabasePasswordAuth(authTransport ?: HttpsAuthTransport(AssisterAuthConfig.PROJECT_URL, AssisterAuthConfig.PUBLISHABLE_KEY)) { app.assister.core.time.SystemAccountTimeZoneProvider().current().id }
    val coordinator = AccountSessionCoordinator(
        auth = auth,
        profiles = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: app.assister.core.auth.PersonalWorkspace?) {
                host.switchTo(DatabaseProfile.Cloud(userId, workspace?.id, workspace?.timeZone))
            }
            override suspend fun hasUnsentChangesBeforeExit(): Boolean {
                val session = checkNotNull(host.session.value)
                // При быстром выходе Compose ещё может выполнять стартовые записи в Room.
                kotlinx.coroutines.withTimeout(30_000) { session.startupFinished.await() }
                val active = session.graph
                return active.revisionDownload.pauseAndCheckQueue(active.unsentChanges())
            }
            override suspend fun matchesPendingIds(ids: Set<String>): Boolean =
                checkNotNull(host.session.value).graph.unsentChanges().first().map { it.id }.toSet() == ids

            override suspend fun discardBeforeExit(ids: Set<String>, clearCredentials: suspend () -> Boolean): Boolean =
                checkNotNull(host.session.value).graph.revisionDownload.discardBeforeExit(ids, clearCredentials)

            override suspend fun deletionIds() = checkNotNull(host.session.value).graph.revisionDownload.deletionIds()
            override suspend fun removeDeletedAccount(id: String) {
                checkNotNull(host.session.value).graph.appDirectories.removeDeletedProfile(id)
            }
            override fun resumeAfterBlockedExit() { checkNotNull(host.session.value).graph.revisionDownload.resumeAfterBlockedExit() }
            override suspend fun openLocal() {
                host.switchTo(DatabaseProfile.Local)
                ReminderOwner.select("local")
            }
        },
        store = sessionStore,
        epochSeconds = { System.currentTimeMillis() / 1000 },
    )
    host = DesktopProfileHost(createGraphFactory<DesktopAppGraph.Factory>(), ScopedAccountController(coordinator, accountScope, discardScopes = SignOutScope.entries.toSet(), codeTransport = authTransport as? app.assister.core.auth.EmailCodeTestTransport))
    runBlocking { host.switchTo(DatabaseProfile.Local) }
    // Временный локальный граф не должен раскрыть заголовки до окончания восстановления.
    accountScope.launch(Dispatchers.IO) {
        coordinator.status.map { (it as? AccountStatus.SignedIn)?.userId?.lowercase() }
            .distinctUntilChanged().collect { userId ->
                if (userId == null) {
                    ReminderOwner.pauseCloud()
                    setDesktopReminderAuthorization(null)
                } else {
                    val owner = "cloud_$userId"
                    setDesktopReminderAuthorization(owner)
                    ReminderOwner.select(owner)
                }
            }
    }
    accountScope.launch { coordinator.monitorSession() }
    try {
        onAccountCoordinatorReady(coordinator)
        onProfileHostReady(host)
        application(exitProcessOnExit = false) {
            SideEffect { onExitReady { exitApplication() } }
            LaunchedEffect(coordinator) {
                coordinator.restore()
                val error = (coordinator.status.value as? app.assister.core.auth.AccountStatus.LocalError)?.reason
                if (host.session.value?.profile == DatabaseProfile.Local &&
                    (error == null || error == app.assister.core.auth.AccountError.SessionExpired)) {
                    ReminderOwner.select("local")
                }
            }
            DesktopProfileHostContent(host) { session ->
                DesktopProfileWindows(session, onMonitorReady)
            }
        }
    } finally {
        host.compositionEnded()
        runBlocking {
            accountScope.coroutineContext[Job]?.cancelAndJoin()
            try {
                host.close()
            } finally {
                withContext(Dispatchers.IO) { setDesktopReminderAuthorization(null) }
            }
        }
    }
}

private class DesktopProfileRuntime(
    session: DesktopProfileGraphSession,
    onMonitorReady: (WeekBoundaryMonitor) -> Unit,
) {
    val graph = session.graph
    val lifecycle = LifecycleRegistry()
    val firstLaunch = DesktopFirstLaunchState(graph.appDirectories)
    val showWelcome = session.profile == DatabaseProfile.Local && firstLaunch.shouldShowWelcome()
    val shortcuts = if (graph.hostOs == HostOs.Windows) ShortcutLabels.Windows else ShortcutLabels.MacOs
    val weekMonitor = graph.weekBoundaryMonitor
    val backgroundScope = session.scope
    val root: app.assister.root.api.RootComponent
    var previousApplicationId: Int? = null
    val quickAddFocusRequest = MutableStateFlow(0)
    val menuBarClick = MutableStateFlow<MenuBarClick?>(null)
    val mainWindowVisible = MutableStateFlow(true)
    val onboardingComplete = MutableStateFlow(!showWelcome)
    val onboardingBusy = MutableStateFlow(false)
    val onboardingError = MutableStateFlow<String?>(null)
    val backgroundMode = graph.backgroundMode
    val globalHotKey = graph.globalHotKey

    init {
        if (session.profile == DatabaseProfile.Local) firstLaunch.adoptExistingProfileIfNeeded()
        if (!showWelcome) {
            runBlocking { graph.appStartup.run(backgroundScope, ::logStartup) }
            onMonitorReady(weekMonitor)
        }
        root = runOnUiThread {
            graph.rootComponentFactory(DefaultComponentContext(lifecycle = lifecycle), RootLayout.Desktop)
        }
        session.startupFinished.complete(Unit)
    }
}

@Composable
private fun ApplicationScope.DesktopProfileWindows(
    session: DesktopProfileGraphSession,
    onMonitorReady: (WeekBoundaryMonitor) -> Unit,
) {
    val runtime = remember(session) { DesktopProfileRuntime(session, onMonitorReady) }
    val graph = runtime.graph
    val lifecycle = runtime.lifecycle
    val firstLaunch = runtime.firstLaunch
    val shortcuts = runtime.shortcuts
    val weekMonitor = runtime.weekMonitor
    val backgroundScope = runtime.backgroundScope
    val root = runtime.root
    val quickAddFocusRequest = runtime.quickAddFocusRequest
    val menuBarClick = runtime.menuBarClick
    val mainWindowVisible = runtime.mainWindowVisible
    val onboardingComplete = runtime.onboardingComplete
    val onboardingBusy = runtime.onboardingBusy
    val onboardingError = runtime.onboardingError
    val backgroundMode = runtime.backgroundMode
    val globalHotKey = runtime.globalHotKey
    DisposableEffect(runtime) {
        val hook = Thread(globalHotKey::stop, "assister-hotkey-shutdown")
        Runtime.getRuntime().addShutdownHook(hook)
        onDispose {
            runCatching { Runtime.getRuntime().removeShutdownHook(hook) }
            lifecycle.destroy()
        }
    }
        val onboardingDone by onboardingComplete.collectAsState()
        val isOnboardingBusy by onboardingBusy.collectAsState()
        val currentOnboardingError by onboardingError.collectAsState()
        LaunchedEffect(onboardingDone, weekMonitor) {
            if (onboardingDone) {
                // Монитор использует базу профиля: закрытие базы должно дождаться его отмены.
                val task = backgroundScope.launch { weekMonitor.run(::logWeekBoundaryError) }
                try { task.join() } finally { task.cancel() }
            }
        }
        if (!onboardingDone) {
            Window(
                onCloseRequest = ::exitApplication,
                title = APP_NAME,
                icon = AppIcon.painter,
                state = rememberWindowState(
                    width = app.assister.core.ui.theme.AssisterSizes.Desktop.welcomeWidth,
                    height = app.assister.core.ui.theme.AssisterSizes.Desktop.welcomeHeight,
                ),
                content = {
                    AssisterTheme(formFactor = AssisterFormFactor.Desktop, shortcuts = shortcuts) {
                        val login by graph.accountController.status.collectAsState()
                        WelcomeScreen(
                            onContinue = { zone ->
                                onboardingBusy.value = true
                                onboardingError.value = null
                                backgroundScope.launch {
                                    // Выбранный пояс сохраняется до запуска: шаг пояса его не перезапишет.
                                    runCatching { graph.loadAccountTimeZone(zone); graph.appStartup.run(backgroundScope, ::logStartup) }
                                        .onSuccess { firstLaunch.complete(); onMonitorReady(weekMonitor); onboardingComplete.value = true }
                                        .onFailure { onboardingError.value = "Не удалось сохранить профиль: ${it.message ?: "неизвестная ошибка"}" }
                                    onboardingBusy.value = false
                                }
                            },
                            error = currentOnboardingError,
                            onSignIn = graph.accountController::signIn,
                            onRegister = graph.accountController::register,
                            google = graph.accountController.google?.collectAsState()?.value,
                            onGoogle = graph.accountController::googleLogin,
                            emailCode = graph.accountController.emailCode?.collectAsState()?.value,
                            onRequestCode = graph.accountController::requestEmailCode,
                            onVerifyCode = graph.accountController::verifyEmailCode,
                            recovery = login as? app.assister.core.auth.AccountStatus.Recovery,
                            onRecover = graph.accountController::recover,
                            confirmationEmail = (login as? app.assister.core.auth.AccountStatus.CheckEmail)?.email,
                            signInError = (login as? app.assister.core.auth.AccountStatus.LocalError)?.messageForUser(),
                            busy = isOnboardingBusy || login == app.assister.core.auth.AccountStatus.SigningIn,
                        )
                    }
                },
            )
            return
        }
        val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
        val windowVisible by mainWindowVisible.collectAsState()
        LaunchedEffect(root, windowVisible, windowState.isMinimized) {
            root.sync?.setWindowVisible(windowVisible && !windowState.isMinimized)
        }
        LifecycleController(lifecycleRegistry = lifecycle, windowState = windowState)
        LaunchedEffect(globalHotKey) {
            globalHotKey.events.collect { event ->
                when (event) {
                    is GlobalHotKeyEvent.QuickAdd -> {
                        runtime.previousApplicationId = event.sourceProcessId
                        quickAddFocusRequest.value += 1
                        root.showGlobalQuickAdd()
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
                quickAdd = { mainWindowVisible.value = true; root.showGlobalQuickAdd() },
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
            title = APP_NAME,
            icon = AppIcon.painter,
            content = {
                DisposableEffect(window, weekMonitor) {
                    val stopListening = listenForWeekRefresh(window, weekMonitor::requestRefresh)
                    onDispose(stopListening)
                }
                AssisterTheme(formFactor = AssisterFormFactor.Desktop, shortcuts = shortcuts) {
                    graph.rootUi.Content(root, Modifier.fillMaxSize())
                    val status by graph.accountController.status.collectAsState()
                    if (status == app.assister.core.auth.AccountStatus.Deleted) {
                        app.assister.core.ui.components.TransientNotice("Аккаунт удалён")
                    }
                }
            },
        )
        val quickAdd by root.quickAdd.subscribeAsState()
        val focusRequest by quickAddFocusRequest.collectAsState()
        val menuClick by menuBarClick.collectAsState()
        val boardState by root.board.uiState.collectAsState()
        val hotKeyState by globalHotKey.state.collectAsState()
        quickAdd.child?.instance?.let { component ->
            QuickAddWindow(component, focusRequest, root::dismissQuickAdd) {
                globalHotKey.restoreFocus(runtime.previousApplicationId)
                runtime.previousApplicationId = null
            }
        }
        menuClick?.let { click ->
            DesktopMenuBarWindow(
                position = click,
                state = boardState,
                shortcuts = shortcuts,
                onQuickAdd = { menuBarClick.value = null; root.showGlobalQuickAdd() },
                onVoice = { menuBarClick.value = null; mainWindowVisible.value = true; windowState.isMinimized = false; root.showGlobalVoice() },
                onOpen = { menuBarClick.value = null; mainWindowVisible.value = true; windowState.isMinimized = false },
                onSettings = { menuBarClick.value = null; mainWindowVisible.value = true; windowState.isMinimized = false; root.showSettings() },
                onQuit = ::exitApplication,
                onDismiss = { menuBarClick.value = null },
                hotKeyAvailable = hotKeyState == app.assister.core.system.GlobalHotKeyState.Registered,
            )
        }

}

private fun logStartup(result: StartupResult) {
    when (result) {
        is StartupResult.Completed -> println("${result.step}: ${result.summary}")
        is StartupResult.Failed -> {
            System.err.println("${result.step}: не удалось, шаг повторится при следующем запуске")
            result.error.printStackTrace()
        }
    }
}

private fun logWeekBoundaryError(error: Throwable) {
    System.err.println("Не удалось обработать границу недели. Проверка повторится.")
    error.printStackTrace()
}

/** Компоненты Decompose создаются на главном потоке Swing. */
private fun <T> runOnUiThread(block: () -> T): T {
    if (SwingUtilities.isEventDispatchThread()) return block()
    var result: Result<T>? = null
    SwingUtilities.invokeAndWait { result = runCatching(block) }
    return requireNotNull(result).getOrThrow()
}
