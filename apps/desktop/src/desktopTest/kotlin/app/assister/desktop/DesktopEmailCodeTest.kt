package app.assister.desktop

import app.assister.core.auth.*
import app.assister.core.database.DatabaseProfile
import dev.zacsweers.metro.createGraphFactory
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class DesktopEmailCodeTest {
    @Test fun codeOpensOnlyItsOwnProfileAndRepeatedLoginReusesIt(): Unit = runBlocking {
        val home = Files.createTempDirectory("assister-h04")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val server = DesktopEmailCodeTransport()
        lateinit var graphs: DesktopProfileGraphs
        lateinit var current: DesktopProfileGraphSession
        val switcher = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) {
                current = graphs.switchTo(DatabaseProfile.Cloud(userId, requireNotNull(workspace).id))
            }
            override suspend fun openLocal() { current = graphs.switchTo(DatabaseProfile.Local) }
        }
        var record: String? = null
        val store = object : ProtectedSessionStore {
            override suspend fun read() = record?.let { ProtectedSessionRead.Found(it) } ?: ProtectedSessionRead.Missing
            override suspend fun write(value: String): Boolean { record = value; return true }
            override suspend fun clear(): Boolean { record = null; return true }
        }
        val auth = SupabasePasswordAuth(server) { "Europe/Minsk" }
        val manager = AccountSessionCoordinator(auth, switcher, store) { System.currentTimeMillis() / 1000 }
        val controller = ScopedAccountController(manager, scope, codeTransport = server)
        graphs = DesktopProfileGraphs(createGraphFactory<DesktopAppGraph.Factory>(), controller) {}
        val state = requireNotNull(controller.emailCode)
        val email = "test@example.invalid"
        suspend fun request(address: String = email) {
            controller.requestEmailCode(address)
            state.first { it.email == address && it.sent && !it.verifying }
        }
        suspend fun login(): String {
            repeat(2) { controller.verifyEmailCode(email, "123456") }
            val account = controller.status.first { it is AccountStatus.SignedIn } as AccountStatus.SignedIn
            state.first { !it.sent && !it.verifying }
            return account.userId
        }
        try {
            withTimeout(15_000) {
                switcher.openLocal()
                current.graph.database.boardDao().upsertMeta("h04", "local")
                request()
                request("other@example.invalid")
                request()
                controller.verifyEmailCode("other@example.invalid", "123456")
                delay(50)
                assertEquals(0, server.checks)
                repeat(2) { controller.verifyEmailCode(email, "654321") }
                state.first { !it.verifying && it.error == EmailCodeError.Incorrect }
                assertEquals(1, server.checks)
                assertNull(record)
                assertEquals(DatabaseProfile.Local, current.profile)
                val owner = login()
                assertEquals(2, server.checks)
                assertNotNull(record)
                assertNull(current.graph.database.boardDao().meta("h04"))
                current.graph.database.boardDao().upsertMeta("h04", "cloud")
                val profile = current.profile
                manager.signOut()
                assertNull(record)
                assertEquals("local", current.graph.database.boardDao().meta("h04"))
                request()
                assertEquals(owner, login())
                assertEquals(profile, current.profile)
                assertEquals("cloud", current.graph.database.boardDao().meta("h04"))
                manager.signOut()
                request()
                controller.verifyEmailCode(email, "000000")
                state.first { it.expired && !it.verifying }
                assertNull(record)
                assertEquals(DatabaseProfile.Local, current.profile)
                assertEquals(4, server.checks)
            }
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            graphs.close()
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
}
