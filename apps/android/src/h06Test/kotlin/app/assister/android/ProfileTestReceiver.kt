package app.assister.android

import android.content.BroadcastReceiver
import app.assister.data.board.SortKeys
import app.assister.sync.api.SyncIntent
import app.assister.root.api.RootLayout
import app.assister.core.database.entity.ProjectEntity
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.lang.ref.WeakReference
import androidx.lifecycle.lifecycleScope
import android.content.Context
import android.content.ContextWrapper
import dev.zacsweers.metro.createGraphFactory
import android.content.Intent
import android.util.Log
import app.assister.core.auth.AccountError
import app.assister.core.auth.RecoveryAction
import app.assister.core.auth.AssisterAuthConfig
import app.assister.core.auth.AccountStatus
import app.assister.core.auth.AndroidProtectedSessionStore
import app.assister.core.auth.ProtectedSessionRead
import app.assister.core.database.DatabaseProfile
import app.assister.core.system.DeadlineReminder
import app.assister.core.system.impl.AndroidDeadlineReminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

/** Скомпилирован только в изолированный пакет h06test, никогда в обычное приложение. */
class ProfileTestReceiver : BroadcastReceiver() {
    companion object {
        private var watchedActivity: WeakReference<MainActivity>? = null
        private var watching = false
    }
    override fun onReceive(context: Context, intent: Intent) {
        if (context.packageName != "app.assister.android.h06test") return
        val command = intent.getStringExtra("profile")
        if (command !in setOf("rem01Cloud", "rem01Offline", "rem01Online", "loc02", "h03Code", "h15Recover", "h14Register", "y06Auto", "a23Loss", "a23Retry", "a24Global", "a22Discard", "a22Delete", "a22Recover", "a21Prepare", "a21Restart", "local", "a", "b", "seedReminder", "graphFailure", "deliverLocal", "deliverA", "deliverB", "micDialog", "watchActivity", "recreateActivity", "pickerSwitchRace", "secureStore", "authSeed", "authCheck", "authLoggedOut")) return
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope.launch {
            try {
                when (command) {
                    "loc02" -> checkLocalizedStrings()
                    "h03Code" -> withTimeout(12_000) {
                        val app = context.applicationContext as ProfileTestApplication
                        val controller = app.graph.accountController
                        controller.status.first { it == AccountStatus.Local }
                        val state = checkNotNull(controller.emailCode)
                        repeat(2) { controller.requestEmailCode("a@example.invalid") }
                        state.first { it.sent && it.retrySeconds == 60 }
                        state.first { it.retrySeconds in 1..59 }
                        controller.requestEmailCode("A@example.invalid")
                        kotlinx.coroutines.delay(200)
                        check(app.codeRequests == 1)
                        controller.requestEmailCode("b@example.invalid")
                        state.first { it.sent && it.email == "b@example.invalid" }
                        check(app.codeRequests == 2 && app.isLocalProfile)
                        check(AndroidProtectedSessionStore(context).read() == ProtectedSessionRead.Missing)
                        Log.i("H06Test", "H03_CODE_OK")
                    }
                    "h15Recover" -> withTimeout(20_000) {
                        val app = context.applicationContext as ProfileTestApplication
                        val coordinator = app.accountCoordinator
                        val status = coordinator.status
                        app.prepareProfile()
                        app.profileReady.first { it }
                        status.first { it == AccountStatus.Local }
                        val email = "a@example.invalid"
                        coordinator.signIn(email, "old-password")
                        val original = status.value as AccountStatus.SignedIn
                        app.profileReady.first { it }
                        val project = ProjectEntity(
                            "33333333-aaaa-4aaa-8aaa-111111111111", "H15", "a", false,
                            createdAt = 1, updatedAt = 1, deletedAt = null,
                        )
                        app.graph.boardDao.createProject(project, emptyList(), emptyList())
                        coordinator.signOut()
                        check(app.isLocalProfile)
                        val controller = app.graph.accountController
                        controller.recover(RecoveryAction.Request(email))
                        check(status.first { it is AccountStatus.Recovery || it is AccountStatus.LocalError } == AccountStatus.Recovery(email))
                        kotlinx.coroutines.yield()
                        val base = AssisterAuthConfig.PROJECT_URL
                        val link = "$base/auth/v1/verify?type=recovery&token=" + "a".repeat(64)
                        val reset = RecoveryAction.Reset(email, link, "test-new-password")
                        controller.recover(reset)
                        check(status.first { it == AccountStatus.Recovery(email, true) || it is AccountStatus.LocalError } == AccountStatus.Recovery(email, true)) { status.value.toString() }
                        kotlinx.coroutines.yield()
                        check(app.isLocalProfile && app.recoveryClosed)
                        check(AndroidProtectedSessionStore(context).read() == ProtectedSessionRead.Missing)
                        controller.recover(reset)
                        status.first { it == AccountStatus.LocalError(AccountError.ExpiredRecovery) }
                        coordinator.signIn(email, "old-password")
                        check(status.value == AccountStatus.LocalError(AccountError.InvalidCredentials))
                        coordinator.signIn(email, "test-new-password")
                        check((status.value as AccountStatus.SignedIn).userId == original.userId)
                        app.profileReady.first { it }
                        check(app.graph.boardDao.observeProjects().first().single().name == "H15")
                        Log.i("H06Test", "H15_RECOVERY_OK")
                    }
                    "h14Register" -> withTimeout(20_000) {
                        val app = context.applicationContext as ProfileTestApplication
                        val status = app.accountCoordinator.status
                        app.prepareProfile()
                        app.profileReady.first { it }
                        status.first { it == AccountStatus.Local }
                        val local = app.graph.boardDao
                        val project = ProjectEntity(
                            "33333333-aaaa-4aaa-8aaa-111111111111", "H14", "a", false,
                            createdAt = 1, updatedAt = 1, deletedAt = null,
                        )
                        local.createProject(project, emptyList(), emptyList())
                        val controller = app.graph.accountController
                        repeat(2) { controller.register("a@example.invalid", "fake-password") }
                        status.first { it is AccountStatus.CheckEmail }
                        check(app.registrationRequests == 1 && app.isLocalProfile)
                        check(AndroidProtectedSessionStore(context).read() == ProtectedSessionRead.Missing)
                        app.accountCoordinator.signIn("a@example.invalid", "fake-password")
                        check(status.value == AccountStatus.LocalError(AccountError.EmailUnconfirmed))
                        check(app.isLocalProfile && local.projectCount() == 1)
                        app.awaitingConfirmation = false
                        app.accountCoordinator.signIn("a@example.invalid", "fake-password")
                        check(status.value is AccountStatus.SignedIn)
                        app.profileReady.first { it }
                        check(!app.isLocalProfile && app.graph.boardDao.projectCount() == 0)
                        check(AndroidProtectedSessionStore(context).read() is ProtectedSessionRead.Found)
                        app.accountCoordinator.signOut()
                        app.prepareProfile()
                        app.profileReady.first { it }
                        check(app.isLocalProfile && app.graph.boardDao.observeProjects().first().single().name == "H14")
                        Log.i("H06Test", "H14_REGISTER_OK")
                    }
                    "y06Auto" -> withTimeout(15_000) {
                        (context.applicationContext as ProfileTestApplication).checkAutomaticSync()
                    }
                    "a23Loss", "a23Retry" -> withTimeout(20_000) {
                        (context.applicationContext as ProfileTestApplication).checkSync(command == "a23Retry")
                    }
                    "a24Global", "a22Discard", "a22Delete", "a22Recover" -> withTimeout(25_000) {
                        val app = context.applicationContext as ProfileTestApplication
                        when (command) {
                            "a24Global" -> app.checkGlobalExit()
                            "a22Discard" -> app.checkDiscard()
                            "a22Delete" -> app.checkInterruptedDeletion()
                            "a22Recover" -> app.checkRecoveredDeletion()
                        }
                    }
                    "a21Prepare", "a21Restart" -> withTimeout(15_000) {
                        val app = context.applicationContext as AssisterApplication
                        val prepare = command == "a21Prepare"
                        if (prepare) {
                            app.accountCoordinator.status.first { it !is AccountStatus.SigningIn }
                            check(app.isLocalProfile)
                            val project = ProjectEntity(
                                "33333333-aaaa-4aaa-8aaa-111111111111", "A21", "a", false,
                                createdAt = 1, updatedAt = 1, deletedAt = null,
                            )
                            app.graph.boardDao.createProject(project, emptyList(), emptyList())
                            app.accountCoordinator.signIn("a@example.invalid", "fake-password")
                        }
                        app.accountCoordinator.status.first { it is AccountStatus.SignedIn }
                        app.profileReady.first { it }
                        val lifecycle = LifecycleRegistry()
                        try {
                            val root = app.graph.rootComponentFactory(DefaultComponentContext(lifecycle), RootLayout.Mobile)
                            lifecycle.resume()
                            val sync = checkNotNull(root.sync)
                            if (prepare) {
                                sync.uiState.first { it.canImport }
                                sync.onIntent(SyncIntent.PreviewImport)
                                sync.uiState.first { it.preview?.names?.contains("A21") == true }
                                sync.onIntent(SyncIntent.CancelImport)
                                sync.uiState.first { !it.importBusy && it.preview == null }
                                check(app.graph.boardDao.meta("sync.h07.operation") == null)
                                sync.onIntent(SyncIntent.PreviewImport)
                                sync.uiState.first { it.preview != null }
                                sync.onIntent(SyncIntent.ConfirmImport)
                            }
                            // Room публикует метаданные профиля и содержимое очереди разными потоками.
                            sync.uiState.first { !it.importBusy && !it.canImport && it.importNotice != null }
                            val id = checkNotNull(app.graph.boardDao.meta("sync.h07.operation"))
                            val queued = sync.uiState.first { state -> state.changes.any { it.id == id } }
                            check(queued.changes.count { it.id == id } == 1)
                            check(queued.sendLabel != null)
                            Log.i("H06Test", if (prepare) "A21_PREPARE_OK" else "A21_RESTART_OK")
                        } finally {
                            lifecycle.destroy()
                        }
                    }
                    "authLoggedOut" -> {
                        val app = context.applicationContext as AssisterApplication
                        withTimeout(15_000) { app.accountCoordinator.status.first { it !is AccountStatus.SigningIn } }
                        check(app.accountCoordinator.status.value == AccountStatus.Local)
                        check(app.isLocalProfile && app.graph.boardDao.meta("h06-auth-check") == "local")
                        check(AndroidProtectedSessionStore(context).read() == ProtectedSessionRead.Missing)
                        Log.i("H06Test", "H06_ANDROID_LOGOUT_RESTART_OK")
                    }
                    "authSeed" -> {
                        val app = context.applicationContext as AssisterApplication
                        withTimeout(15_000) { app.accountCoordinator.status.first { it !is AccountStatus.SigningIn } }
                        check(app.isLocalProfile)
                        app.graph.boardDao.upsertMeta("h06-auth-check", "local")
                        app.accountCoordinator.signIn("a@example.invalid", "fake-password")
                        check((app.accountCoordinator.status.value as AccountStatus.SignedIn).userId == "11111111-aaaa-4aaa-8aaa-111111111111")
                        check(app.graph.boardDao.meta("h06-auth-check") == null)
                        app.graph.boardDao.upsertMeta("h06-auth-check", "A")
                        Log.i("H06Test", "H06_ANDROID_AUTH_SEEDED")
                    }
                    "authCheck" -> {
                        val app = context.applicationContext as AssisterApplication
                        val signedIn = withTimeout(30_000) { app.accountCoordinator.status.first { it is AccountStatus.SignedIn } } as AccountStatus.SignedIn
                        check(signedIn.userId == "11111111-aaaa-4aaa-8aaa-111111111111")
                        check(app.graph.boardDao.meta("h06-auth-check") == "A")
                        val testApp = app as ProfileTestApplication
                        testApp.offlineLogout = true
                        try {
                            app.accountCoordinator.signOut()
                        } finally {
                            testApp.offlineLogout = false
                        }
                        check(app.accountCoordinator.status.value == AccountStatus.LocalError(
                            AccountError.RemoteSignOutUnavailable
                        ))
                        check(AndroidProtectedSessionStore(context).read() == ProtectedSessionRead.Missing)
                        check(app.isLocalProfile && app.graph.boardDao.meta("h06-auth-check") == "local")
                        app.accountCoordinator.signIn("b@example.invalid", "fake-password")
                        check((app.accountCoordinator.status.value as AccountStatus.SignedIn).userId == "22222222-bbbb-4bbb-8bbb-222222222222")
                        check(app.graph.boardDao.meta("h06-auth-check") == null)
                        app.graph.boardDao.upsertMeta("h06-auth-check", "B")
                        app.accountCoordinator.signOut()
                        app.accountCoordinator.signIn("a@example.invalid", "fake-password")
                        check(app.graph.boardDao.meta("h06-auth-check") == "A")
                        app.accountCoordinator.signOut()
                        check(app.isLocalProfile && app.graph.boardDao.meta("h06-auth-check") == "local")
                        Log.i("H06Test", "H06_ANDROID_RESTART_SWITCH_LOGOUT_OK")
                    }
                    "secureStore" -> kotlinx.coroutines.withContext(Dispatchers.IO) {
                        val store = AndroidProtectedSessionStore(context)
                        val prefs = context.getSharedPreferences("assister.auth.secure", Context.MODE_PRIVATE)
                        val sample = "only-test-data-17fa"
                        try {
                            check(store.clear())
                            check(store.read() == ProtectedSessionRead.Missing)
                            check(store.write(sample))
                            check(prefs.getString("session", null)?.contains(sample) == false)
                            check((store.read() as ProtectedSessionRead.Found).value == sample)
                            val encrypted = checkNotNull(prefs.getString("session", null))
                            check(prefs.edit().putString("session", "broken").commit())
                            check(store.read() == ProtectedSessionRead.Unavailable)
                            check(prefs.getString("session", null) == "broken")
                            check(prefs.edit().putString("session", encrypted).commit())
                            check((store.read() as ProtectedSessionRead.Found).value == sample)
                            java.security.KeyStore.getInstance("AndroidKeyStore").apply {
                                load(null)
                                deleteEntry("assister.auth.session.v1")
                            }
                            check(store.read() == ProtectedSessionRead.Unavailable)
                            check(prefs.getString("session", null) == encrypted)
                        } finally {
                            check(store.clear())
                        }
                        check(store.read() == ProtectedSessionRead.Missing)
                    }
                    "pickerSwitchRace" -> {
                        val app = context.applicationContext as AssisterApplication
                        val picker = app.graph.filePicker
                        val pendingPicker = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            picker.pickSaveLocation("h06-race-test.json")
                        }
                        try {
                            app.switchProfile(DatabaseProfile.Cloud("22222222-bbbb-4bbb-8bbb-222222222222"))
                        } finally {
                            pendingPicker.cancel()
                        }
                    }
                    "watchActivity" -> {
                        val app = context.applicationContext as AssisterApplication
                        val prefs = context.getSharedPreferences("h06_lifecycle_test", Context.MODE_PRIVATE)
                        prefs.edit().clear().apply()
                        check(!watching)
                        watching = true
                        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                                if (activity is MainActivity) {
                                    watchedActivity = WeakReference(activity)
                                    prefs.edit().putInt("created", prefs.getInt("created", 0) + 1).apply()
                                }
                            }
                            override fun onActivityStarted(activity: Activity) = Unit
                            override fun onActivityResumed(activity: Activity) {
                                if (activity is MainActivity) watchedActivity = WeakReference(activity)
                            }
                            override fun onActivityPaused(activity: Activity) = Unit
                            override fun onActivityStopped(activity: Activity) = Unit
                            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                            override fun onActivityDestroyed(activity: Activity) {
                                if (activity is MainActivity && activity.isChangingConfigurations) {
                                    prefs.edit().putInt("recreated", prefs.getInt("recreated", 0) + 1).apply()
                                }
                            }
                        })
                    }
                    "recreateActivity" -> checkNotNull(watchedActivity?.get()) { "No watched activity" }.recreate()
                    "micDialog" -> {
                        val app = context.applicationContext as AssisterApplication
                        val prefs = context.getSharedPreferences("h06_mic_test", Context.MODE_PRIVATE)
                        prefs.edit().putString("state", "waiting").apply()
                        val callback = object : Application.ActivityLifecycleCallbacks {
                            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                            override fun onActivityStarted(activity: Activity) = Unit
                            override fun onActivityResumed(activity: Activity) {
                                if (activity !is MainActivity) return
                                app.unregisterActivityLifecycleCallbacks(this)
                                val recognizer = app.graph.speechRecognizer
                                activity.lifecycleScope.launch {
                                    try {
                                        recognizer.requestPermissions()
                                        prefs.edit().putString("state", "completed").apply()
                                    } finally {
                                        if (prefs.getString("state", "") == "waiting") {
                                            prefs.edit().putString("state", "cancelled").apply()
                                        }
                                    }
                                }
                            }
                            override fun onActivityPaused(activity: Activity) = Unit
                            override fun onActivityStopped(activity: Activity) = Unit
                            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                            override fun onActivityDestroyed(activity: Activity) = Unit
                        }
                        app.registerActivityLifecycleCallbacks(callback)
                        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    "graphFailure" -> {
                        val root = context.filesDir.resolve("h06-failure-test").apply { mkdirs() }
                        val isolated = object : ContextWrapper(context.applicationContext) {
                            override fun getFilesDir() = root
                        }
                        val manager = AndroidProfileGraphs(isolated, createGraphFactory<AndroidAppGraph.Factory>(), TestSyncTransport(isolated))
                        try {
                            val old = manager.switchTo(DatabaseProfile.Local) {}
                            var failed = false
                            try {
                                manager.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111"), afterStopped = { error("test cleanup failure") }) {}
                            } catch (_: IllegalStateException) { failed = true }
                            check(failed && !old.job.isActive)
                            var cleanupCount = 0
                            manager.switchTo(DatabaseProfile.Cloud("22222222-bbbb-4bbb-8bbb-222222222222"), afterStopped = { cleanupCount++ }) {}
                            check(cleanupCount == 1)
                        } finally {
                            manager.close {}
                            root.deleteRecursively()
                        }
                    }
                    "deliverLocal" -> AndroidDeadlineReminders.deliver(context, "h06-reminder", "local")
                    "deliverA" -> AndroidDeadlineReminders.deliver(context, "h06-reminder", "cloud_11111111-aaaa-4aaa-8aaa-111111111111")
                    "deliverB" -> AndroidDeadlineReminders.deliver(context, "h06-reminder", "cloud_22222222-bbbb-4bbb-8bbb-222222222222")
                    "rem01Cloud", "rem01Offline", "rem01Online" -> {
                        val app = context.applicationContext as AssisterApplication
                        val status = withTimeout(8_000) {
                            app.accountCoordinator.status.first { it !is AccountStatus.SigningIn }
                        }
                        if (command == "rem01Offline") {
                            check(status == AccountStatus.LocalError(AccountError.Network))
                            check(app.isLocalProfile && app.graph.boardDao.meta("h06-auth-check") == "local")
                            check(AndroidProtectedSessionStore(context).read() is ProtectedSessionRead.Found)
                            Log.i("H06Test", "REM01_NETWORK_ERROR_LOCAL_SESSION_RETAINED")
                        } else {
                            check(status is AccountStatus.SignedIn && status.userId == "11111111-aaaa-4aaa-8aaa-111111111111")
                            val dao = app.graph.boardDao
                            check(dao.meta("h06-auth-check") == "A")
                            if (command == "rem01Cloud") {
                                check(context.getSharedPreferences("rem01", Context.MODE_PRIVATE)
                                    .edit().putBoolean("checkNetwork", true).commit())
                                val now = java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Minsk"))
                                val due = now.plusMinutes(17).withSecond(0).withNano(0)
                                val millis = now.toInstant().toEpochMilli()
                                val card = checkNotNull(dao.addInboxCard(
                                    id = java.util.UUID.randomUUID().toString(),
                                    title = "REM01 Cloud",
                                    source = "manual",
                                    now = millis,
                                    nextKey = SortKeys::after,
                                ))
                                check(dao.setInboxCardDeadlineWithTime(
                                    cardId = card.id,
                                    deadline = due.toLocalDate().toString(),
                                    deadlineTime = due.toLocalTime().toString(),
                                    now = millis + 1,
                                ))
                            }
                            check(dao.observeReminderCards().first().any { it.title == "REM01 Cloud" })
                            Log.i("H06Test", "REM01_CLOUD_CARD_OK")
                        }
                    }
                    "seedReminder" -> {
                        val now = System.currentTimeMillis()
                        AndroidDeadlineReminders(context).replace(listOf(DeadlineReminder("h06-reminder", "H06_PRIVATE", "h06", now + intent.getLongExtra("delayMillis", 600_000L).coerceIn(0L, 600_000L), now + 900_000)))
                    }
                    else -> {
                        val profile = when (command) {
                            "local" -> DatabaseProfile.Local
                            "a" -> DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")
                            else -> DatabaseProfile.Cloud("22222222-bbbb-4bbb-8bbb-222222222222")
                        }
                        (context.applicationContext as AssisterApplication).switchProfile(profile)
                    }
                }
                Log.i("H06Test", "H06_TEST_OK")
                pending.resultCode = 1
            } catch (error: Exception) {
                Log.e("H06Test", "H06_TEST_FAILED", error)
                pending.resultCode = 0
            } finally {
                pending.finish()
                scope.cancel()
            }
        }
    }
}
