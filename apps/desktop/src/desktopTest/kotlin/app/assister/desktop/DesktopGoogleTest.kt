package app.assister.desktop

import app.assister.core.auth.*
import app.assister.core.database.DatabaseProfile
import dev.zacsweers.metro.createGraphFactory
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.atomic.AtomicInteger

class DesktopGoogleTest {
    @Test fun verifierAndCodeAreBoundAndSingleUse() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", challenge(verifier))
        val grant = GoogleGrant(challenge(verifier))
        assertFalse(grant.redeem("wrong", verifier))
        assertFalse(grant.redeem(grant.code, "wrong"))
        assertTrue(grant.redeem(grant.code, verifier))
        assertFalse(grant.redeem(grant.code, verifier))
    }

    private val browser = HttpClient.newHttpClient()
    private fun visit(uri: URI, post: Boolean = false): HttpResponse<String> {
        val request = HttpRequest.newBuilder(uri).timeout(java.time.Duration.ofSeconds(3))
        if (post) request.POST(HttpRequest.BodyPublishers.noBody())
        return browser.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    @Test fun browserAndProfileLifecycle(): Unit = runBlocking {
        var choice = "cancel"
        val launches = AtomicInteger()
        val server = DesktopGoogleTransport(timeoutMillis = 2000) { start ->
            launches.incrementAndGet()
            if (choice != "wait") {
                assertTrue(visit(start).body().contains("google@example.invalid"))
                val redirect = visit(start.resolve(choice), true)
                assertEquals(303, redirect.statusCode())
                val target = start.resolve(redirect.headers().firstValue("location").get())
                assertEquals(400, visit(URI(target.toString().replace("state=", "state=invalid"))).statusCode())
                if (choice == "ok") assertEquals(400, visit(URI(target.toString().substringBefore("&code=") + "&code=cancel")).statusCode())
                assertEquals(400, visit(start.resolve(choice), true).statusCode())
                assertEquals(200, visit(target).statusCode())
            }
        }
        val home = Files.createTempDirectory("assister-h13")
        val previous = System.getProperty("user.home")
        System.setProperty("user.home", home.toString())
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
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
        val controller = ScopedAccountController(manager, scope)
        graphs = DesktopProfileGraphs(createGraphFactory<DesktopAppGraph.Factory>(), controller) {}
        val state = requireNotNull(controller.google)
        suspend fun attempt(result: GoogleLogin) {
            val before = launches.get()
            repeat(2) { controller.googleLogin(false) }
            state.first { it == GoogleLogin.Waiting }
            val outcome = state.first { it != GoogleLogin.Waiting }
            assertEquals(result, outcome)
            assertEquals(before + 1, launches.get())
        }
        try {
            withTimeout(20_000) {
                switcher.openLocal()
                current.graph.database.boardDao().upsertMeta("h13", "local")
                attempt(GoogleLogin.Cancelled)
                choice = "error"
                attempt(GoogleLogin.Failed)
                choice = "wait"
                attempt(GoogleLogin.TimedOut)
                controller.googleLogin(false)
                state.first { it == GoogleLogin.Waiting }
                controller.googleLogin(true)
                state.first { it == GoogleLogin.Cancelled }
                assertNull(record)
                assertEquals(AccountStatus.Local, controller.status.value)
                assertEquals(DatabaseProfile.Local, current.profile)
                choice = "ok"
                attempt(GoogleLogin.Ready)
                val profile = assertIs<DatabaseProfile.Cloud>(current.profile)
                assertNotNull(record)
                assertNull(current.graph.database.boardDao().meta("h13"))
                current.graph.database.boardDao().upsertMeta("h13", "cloud")
                manager.signOut()
                assertNull(record)
                assertEquals("local", current.graph.database.boardDao().meta("h13"))
                attempt(GoogleLogin.Ready)
                assertEquals(profile, current.profile)
                assertEquals("cloud", current.graph.database.boardDao().meta("h13"))
            }
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            graphs.close()
            System.setProperty("user.home", previous)
            home.toFile().deleteRecursively()
        }
    }
}
