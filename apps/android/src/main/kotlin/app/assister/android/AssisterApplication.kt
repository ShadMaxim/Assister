package app.assister.android

import android.app.Application
import android.content.Intent
import android.view.View
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import app.assister.core.platform.cloudProfileDirectoryName
import app.assister.core.system.impl.AndroidDeadlineReminders
import app.assister.core.system.impl.ReminderAuthorization
import app.assister.core.auth.AccountStatus
import android.util.Log
import app.assister.core.startup.StartupResult
import app.assister.core.database.DatabaseProfile
import app.assister.core.auth.removeDeletedProfile
import app.assister.core.auth.AccountProfileSwitcher
import app.assister.core.auth.AccountSessionCoordinator
import app.assister.core.auth.AssisterAuthConfig
import app.assister.core.auth.AuthTransport
import app.assister.core.auth.ProtectedSessionStore
import app.assister.core.auth.HttpsAuthTransport
import app.assister.core.auth.AndroidProtectedSessionStore
import app.assister.core.auth.ScopedAccountController
import app.assister.core.auth.SignOutScope
import app.assister.core.auth.SupabasePasswordAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import dev.zacsweers.metro.createGraphFactory
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runBlocking

/** Владеет графом на время жизни процесса: Activity пересоздаётся, база и синглтоны остаются. */
open class AssisterApplication : Application(), ReminderAuthorization {
    override val authorizedReminderProfile: String?
        get() {
            if (!::accountCoordinator.isInitialized) return null
            val signedIn = accountCoordinator.status.value as? AccountStatus.SignedIn ?: return null
            return "cloud_" + cloudProfileDirectoryName(signedIn.userId)
        }

    lateinit var graph: AndroidAppGraph
        private set

    internal lateinit var firstLaunch: AndroidFirstLaunchState
        private set

    internal lateinit var accountCoordinator: AccountSessionCoordinator
        private set
    private lateinit var profileGraphs: AndroidProfileGraphs
    private val accountScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var profileSession: AndroidProfileGraphSession
    private val scope get() = profileSession.scope
    internal val profileScope: CoroutineScope get() = profileSession.scope
    private val profilePreparing = AtomicBoolean(false)
    private val profileTransition = Mutex()
    private val activities = mutableSetOf<MainActivity>()
    private var transitionInProgress = false
    private var sessionAvailable = true
    private var activitiesDestroyed: CompletableDeferred<Unit>? = null

    internal val isLocalProfile: Boolean get() = profileSession.profile == DatabaseProfile.Local

    /** Вызывается на главном потоке до привязки Activity к графу. */
    internal fun attachActivity(activity: MainActivity): Boolean {
        activities.add(activity)
        if (!transitionInProgress && sessionAvailable) return true
        hideAndFinish(activity)
        return false
    }

    /** Уведомление поступает после уничтожения Activity и её компонентов. */
    internal fun detachActivity(activity: MainActivity) {
        activities.remove(activity)
        if (activities.isEmpty()) activitiesDestroyed?.complete(Unit)
    }

    private fun hideAndFinish(activity: MainActivity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        activity.window.decorView.visibility = View.INVISIBLE
        graph.filePicker.cancelForProfileChange()
        activity.cancelPendingDocumentRequest()
        activity.finish()
    }

    /** Для подтверждённого профиля; вызов пользовательской авторизации подключается отдельно. */
    internal suspend fun switchProfile(profile: DatabaseProfile) = withContext(Dispatchers.Main.immediate) {
        if (profile is DatabaseProfile.Cloud) cloudProfileDirectoryName(profile.accountId)
        profileGraphs.checkOutsideSession()
        profileTransition.withLock {
            withContext(NonCancellable) {
            var reopen = false
            transitionInProgress = true
            sessionAvailable = false
            mutableProfileReady.value = false
            try {
                val next = profileGraphs.switchTo(profile, afterStopped = {
                    val reminderProfile = when (profile) {
                        DatabaseProfile.Local -> "local"
                        is DatabaseProfile.Cloud -> "cloud_" + cloudProfileDirectoryName(profile.accountId)
                    }
                    AndroidDeadlineReminders.activateProfile(applicationContext, reminderProfile)
                }) {
                    reopen = activities.any { it.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || it.hasPendingDocumentRequest }
                    while (activities.isNotEmpty()) {
                        val waiter = CompletableDeferred<Unit>()
                        activitiesDestroyed = waiter
                        activities.toList().forEach(::hideAndFinish)
                        waiter.await()
                    }
                    activitiesDestroyed = null
                }
                profileSession = next
                graph = next.graph
                sessionAvailable = true
                profilePreparing.set(false)
                if (profile != DatabaseProfile.Local || !firstLaunch.shouldShowWelcome()) prepareProfile()
            } finally {
                activitiesDestroyed = null
                transitionInProgress = false
            }
            if (reopen) startActivity(Intent(this@AssisterApplication, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
    private val mutableProfileReady = MutableStateFlow(false)

    /** Основные шаги запуска выполнены: пояс загружен, пропущенные недели закрыты. */
    val profileReady: StateFlow<Boolean> = mutableProfileReady.asStateFlow()

    internal open val transport: app.assister.data.board.OperationTransport by lazy { app.assister.data.board.defaultSyncTransport() }
    protected open fun createAuthTransport(): AuthTransport = HttpsAuthTransport(AssisterAuthConfig.PROJECT_URL, AssisterAuthConfig.PUBLISHABLE_KEY)
    protected open fun createSessionStore(): ProtectedSessionStore = AndroidProtectedSessionStore(this)

    override fun onCreate() {
        super.onCreate()
        val authTransport = createAuthTransport()
        val auth = SupabasePasswordAuth(authTransport) { app.assister.core.time.SystemAccountTimeZoneProvider().current().id }
        val coordinator = AccountSessionCoordinator(auth, object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: app.assister.core.auth.PersonalWorkspace?) { switchProfile(DatabaseProfile.Cloud(userId, workspace?.id, workspace?.timeZone)) }
            override suspend fun hasUnsentChangesBeforeExit(): Boolean {
                kotlinx.coroutines.withTimeout(30_000) { profileReady.first { it } }
                val active = this@AssisterApplication.graph
                return active.revisionDownload.pauseAndCheckQueue(active.unsentChanges())
            }
            override suspend fun matchesPendingIds(ids: Set<String>): Boolean =
                this@AssisterApplication.graph.unsentChanges().first().map { it.id }.toSet() == ids

            override suspend fun discardBeforeExit(ids: Set<String>, clearCredentials: suspend () -> Boolean): Boolean =
                this@AssisterApplication.graph.revisionDownload.discardBeforeExit(ids, clearCredentials)

            override suspend fun deletionIds() = this@AssisterApplication.graph.revisionDownload.deletionIds()
            override suspend fun removeDeletedAccount(id: String) {
                this@AssisterApplication.graph.appDirectories.removeDeletedProfile(id)
            }
            override fun resumeAfterBlockedExit() { this@AssisterApplication.graph.revisionDownload.resumeAfterBlockedExit() }
            override suspend fun openLocal() { switchProfile(DatabaseProfile.Local) }
        }, createSessionStore()) { System.currentTimeMillis() / 1000 }
        accountCoordinator = coordinator
        profileGraphs = AndroidProfileGraphs(this, createGraphFactory<AndroidAppGraph.Factory>(), transport, ScopedAccountController(coordinator, accountScope, discardScopes = setOf(SignOutScope.Local), codeTransport = authTransport as? app.assister.core.auth.EmailCodeTestTransport))
        profileSession = runBlocking { profileGraphs.switchTo(DatabaseProfile.Local) {} }
        graph = profileSession.graph
        firstLaunch = AndroidFirstLaunchState(this, graph.appDirectories)
        // При первом запуске профиль готовится после онбординга, чтобы не записать пояс устройства раньше выбранного.
        if (!firstLaunch.shouldShowWelcome()) prepareProfile()
        accountScope.launch {
            coordinator.restore()
            profileTransition.withLock {
                // Временная ошибка восстановления не означает выход из аккаунта.
                val error = (coordinator.status.value as? AccountStatus.LocalError)?.reason
                if (isLocalProfile && (error == null || error == app.assister.core.auth.AccountError.SessionExpired ||
                        !AndroidDeadlineReminders.hasCloudSchedule(applicationContext))) {
                    AndroidDeadlineReminders.activateProfile(applicationContext, "local")
                }
            }
        }
        accountScope.launch { coordinator.monitorSession() }
    }

    /** Запускает подготовку профиля один раз за процесс. Ошибка шага не мешает работе: шаг повторится при следующем запуске. */
    fun prepareProfile() {
        if (!profilePreparing.compareAndSet(false, true)) return
        val session = profileSession
        session.scope.launch {
            session.graph.appStartup.run(session.scope, ::logStartup)
            if (profileSession === session) mutableProfileReady.value = true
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
