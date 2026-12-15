package app.assister.android

import android.content.BroadcastReceiver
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
        if (command !in setOf("a24Global", "a22Discard", "a22Delete", "a22Recover", "a21Prepare", "a21Restart", "local", "a", "b", "seedReminder", "graphFailure", "deliverLocal", "deliverA", "deliverB", "micDialog", "watchActivity", "recreateActivity", "pickerSwitchRace", "secureStore", "authSeed", "authCheck", "authLoggedOut")) return
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope.launch {
            try {
                when (command) {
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
                        val manager = AndroidProfileGraphs(isolated, createGraphFactory<AndroidAppGraph.Factory>())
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
                    "seedReminder" -> {
                        val now = System.currentTimeMillis()
                        AndroidDeadlineReminders(context).replace(listOf(DeadlineReminder("h06-reminder", "H06_PRIVATE", "h06", now + 600_000, now + 900_000)))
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
