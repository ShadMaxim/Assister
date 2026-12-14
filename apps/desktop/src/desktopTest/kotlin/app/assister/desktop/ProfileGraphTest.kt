package app.assister.desktop

import app.assister.core.database.DatabaseProfile
import app.assister.core.auth.LocalOnlyAccountController
import app.assister.core.auth.AccountController
import app.assister.core.auth.AccountStatus
import app.assister.root.api.RootComponent
import app.assister.root.api.RootLayout
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import kotlinx.coroutines.flow.MutableStateFlow
import dev.zacsweers.metro.createGraphFactory
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class ProfileGraphTest {
    @Test fun graphsUseSeparateDatabasesAndPersistTheirOwnData() = runBlocking {
        val home = Files.createTempDirectory("assister-profile-graph")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        val factory = createGraphFactory<DesktopAppGraph.Factory>()
        val accountA = DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")
        val accountB = DatabaseProfile.Cloud("22222222-bbbb-4bbb-8bbb-222222222222")
        try {
            val local = factory.create(DatabaseProfile.Local, LocalOnlyAccountController)
            local.database.boardDao().upsertMeta("profile-test", "local")
            local.database.close()
            val first = factory.create(accountA, LocalOnlyAccountController)
            assertNull(first.database.boardDao().meta("profile-test"))
            first.loadAccountTimeZone()
            assertEquals(accountA.accountId, first.database.boardDao().meta("sync.account"))
            first.database.boardDao().upsertMeta("profile-test", "account-a")
            first.database.close()
            val second = factory.create(accountB, LocalOnlyAccountController)
            assertNull(second.database.boardDao().meta("profile-test"))
            second.database.boardDao().upsertMeta("profile-test", "account-b")
            second.database.close()
            val reopened = factory.create(accountA, LocalOnlyAccountController)
            assertEquals("account-a", reopened.database.boardDao().meta("profile-test"))
            reopened.database.close()
            val localAgain = factory.create(DatabaseProfile.Local, LocalOnlyAccountController)
            assertEquals("local", localAgain.database.boardDao().meta("profile-test"))
            localAgain.database.close()
        } finally {
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
    @Test fun switchWaitsForUiAndStopsOldTasksBeforeOpeningNextGraph() = runBlocking {
        val home = Files.createTempDirectory("assister-profile-switch-graph")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        val hideStarted = CompletableDeferred<Unit>()
        val allowHide = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val manager = DesktopProfileGraphs(createGraphFactory<DesktopAppGraph.Factory>()) {
            hideStarted.complete(Unit)
            allowHide.await()
        }
        try {
            val local = manager.switchTo(DatabaseProfile.Local)
            local.graph.database.boardDao().upsertMeta("profile-test", "local")
            local.scope.launch { try { started.complete(Unit); awaitCancellation() } finally { stopped.complete(Unit) } }
            started.await()
            val transition = async { manager.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")) }
            withTimeout(5_000) { hideStarted.await() }
            assertEquals("local", local.graph.database.boardDao().meta("profile-test"))
            assertTrue(!stopped.isCompleted)
            allowHide.complete(Unit)
            val cloud = withTimeout(5_000) { transition.await() }
            assertTrue(stopped.isCompleted)
            assertNull(cloud.graph.database.boardDao().meta("profile-test"))
        } finally {
            allowHide.complete(Unit)
            manager.close()
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
    @Test fun failedUiDisposalKeepsCurrentGraphOpen() = runBlocking {
        val home = Files.createTempDirectory("assister-profile-hide-failure")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        var failHide = true
        val manager = DesktopProfileGraphs(createGraphFactory<DesktopAppGraph.Factory>()) {
            if (failHide) error("ui disposal failed")
        }
        try {
            val local = manager.switchTo(DatabaseProfile.Local)
            local.graph.database.boardDao().upsertMeta("profile-test", "local")
            assertFailsWith<IllegalStateException> {
                manager.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111"))
            }
            assertEquals("local", local.graph.database.boardDao().meta("profile-test"))
            assertTrue(local.job.isActive)
            failHide = false
        } finally {
            failHide = false
            manager.close()
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
    @Test fun visibilityWaitsForCompositionAcknowledgement() = runBlocking {
        val visibility = DesktopProfileVisibility()
        val hiding = async { visibility.hideAndAwait() }
        yield()
        assertEquals(false, visibility.visible.value)
        assertTrue(!hiding.isCompleted)
        visibility.confirmHidden()
        withTimeout(5_000) { hiding.await() }
        val ended = DesktopProfileVisibility()
        ended.compositionEnded()
        withTimeout(5_000) { ended.hideAndAwait() }
    }
    @Test fun settingsUsesAccountControllerProvidedByProfileGraph() {
        val home = Files.createTempDirectory("assister-account-wiring")
        val previousHome = System.getProperty("user.home")
        val previousAssert = isAssertOnMainThreadEnabled
        System.setProperty("user.home", home.toString())
        isAssertOnMainThreadEnabled = false
        var loginCalled = false
        var logoutCalled = false
        val account = object : AccountController {
            override val status = MutableStateFlow<AccountStatus>(AccountStatus.Local)
            override fun signIn(email: String, password: String) { loginCalled = email == "test@example.invalid" && password == "test-only" }
            override fun signOut(scope: app.assister.core.auth.SignOutScope) { logoutCalled = true }
        }
        val graph = createGraphFactory<DesktopAppGraph.Factory>().create(DatabaseProfile.Local, account)
        val lifecycle = LifecycleRegistry()
        try {
            val root = graph.rootComponentFactory(DefaultComponentContext(lifecycle), RootLayout.Desktop)
            root.showSettings()
            val settings = (root.stack.value.active.instance as RootComponent.Child.Settings).component
            settings.signIn("test@example.invalid", "test-only")
            settings.signOut()
            assertTrue(loginCalled)
            assertTrue(logoutCalled)
        } finally {
            lifecycle.destroy()
            graph.database.close()
            isAssertOnMainThreadEnabled = previousAssert
            System.setProperty("user.home", previousHome)
            home.toFile().deleteRecursively()
        }
    }
    @Test fun cancellingCallerAfterHideStillFinishesProfileTransition(): Unit = runBlocking {
        val home = Files.createTempDirectory("assister-profile-cancel-transition")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        val host = DesktopProfileHost(createGraphFactory<DesktopAppGraph.Factory>())
        val account = DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")
        try {
            val local = host.switchTo(DatabaseProfile.Local)
            local.graph.database.boardDao().upsertMeta("profile-test", "local")
            val transition = launch { host.switchTo(account) }
            withTimeout(5_000) { host.session.first { it == null } }
            transition.cancel()
            host.confirmHidden()
            withTimeout(5_000) { transition.join() }
            assertTrue(transition.isCancelled)
            assertTrue(!local.job.isActive)
            val cloud = requireNotNull(host.session.value)
            assertEquals(account, cloud.profile)
            assertNull(cloud.graph.database.boardDao().meta("profile-test"))
        } finally {
            host.compositionEnded()
            host.close()
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
    @Test fun profileJobCannotWaitOnItsOwnTransition(): Unit = runBlocking {
        val home = Files.createTempDirectory("assister-profile-deadlock")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        val host = DesktopProfileHost(createGraphFactory<DesktopAppGraph.Factory>())
        val release = CompletableDeferred<Unit>()
        try {
            val local = host.switchTo(DatabaseProfile.Local)
            val child = local.scope.async {
                release.await()
                assertFailsWith<IllegalStateException> { host.close() }
            }
            val switching = async { host.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")) }
            withTimeout(5_000) { host.session.first { it == null } }
            release.complete(Unit)
            withTimeout(5_000) { child.await() }
            host.confirmHidden()
            withTimeout(5_000) { switching.await() }
        } finally {
            release.complete(Unit)
            host.compositionEnded()
            host.close()
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
    @Test fun switchWaitsForStoreWorkBeforeClosingDatabase() = runBlocking {
        val home = Files.createTempDirectory("assister-profile-store-drain")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        val started = CompletableDeferred<Unit>()
        val cleanupStarted = CompletableDeferred<Unit>()
        val finishCleanup = CompletableDeferred<Unit>()
        val manager = DesktopProfileGraphs(createGraphFactory<DesktopAppGraph.Factory>()) {}
        try {
            val local = manager.switchTo(DatabaseProfile.Local)
            local.graph.database.boardDao().upsertMeta("profile-test", "local")
            val parent = requireNotNull(local.graph.dispatchers.profileJob)
            val storeJob = SupervisorJob(parent)
            CoroutineScope(Dispatchers.Default + storeJob).launch {
                try { started.complete(Unit); awaitCancellation() }
                finally {
                    withContext(NonCancellable) {
                        cleanupStarted.complete(Unit)
                        finishCleanup.await()
                        check(local.graph.database.boardDao().meta("profile-test") == "local")
                    }
                }
            }
            started.await()
            val transition = async { manager.switchTo(DatabaseProfile.Cloud("11111111-aaaa-4aaa-8aaa-111111111111")) }
            withTimeout(5_000) { cleanupStarted.await() }
            assertTrue(!transition.isCompleted)
            finishCleanup.complete(Unit)
            withTimeout(5_000) { transition.await() }
            assertTrue(!parent.isActive)
        } finally {
            finishCleanup.complete(Unit)
            manager.close()
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }

}
