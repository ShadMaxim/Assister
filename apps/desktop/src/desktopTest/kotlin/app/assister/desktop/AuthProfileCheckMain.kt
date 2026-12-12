package app.assister.desktop

import app.assister.core.auth.AccountError
import app.assister.core.auth.AccountSessionCoordinator
import app.assister.core.auth.AccountStatus
import app.assister.core.auth.AuthResponse
import app.assister.core.auth.AuthSession
import app.assister.core.auth.AuthTransport
import app.assister.core.auth.ProtectedSessionRead
import app.assister.core.auth.ProtectedSessionStore
import app.assister.core.auth.StoredAuthSession
import app.assister.core.auth.StoredSessionCodec
import app.assister.core.database.DatabaseProfile
import java.awt.Frame
import java.awt.Window
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import javax.swing.SwingUtilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private const val USER_A = "11111111-aaaa-4aaa-8aaa-111111111111"
private const val USER_B = "22222222-bbbb-4bbb-8bbb-222222222222"

private class FakeStore : ProtectedSessionStore {
    var record: String? = StoredSessionCodec.encode(StoredAuthSession(AuthSession(USER_A, "a@example.invalid", "fake-access-a", "fake-refresh-a", 3600), 9_000_000_000))
    override suspend fun read(): ProtectedSessionRead = record?.let { ProtectedSessionRead.Found(it) } ?: ProtectedSessionRead.Missing
    override suspend fun write(value: String): Boolean { record = value; return true }
    override suspend fun clear(): Boolean { record = null; return true }
}

private class FakeTransport : AuthTransport {
    @Volatile var offline = false
    override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
        if (offline) error("simulated offline")
        if (path.contains("logout")) return AuthResponse(204, "")
        val user = if (body?.contains("b@example.invalid") == true) USER_B else USER_A
        val email = if (user == USER_A) "a@example.invalid" else "b@example.invalid"
        return AuthResponse(200, """{"access_token":"fake-access","refresh_token":"fake-refresh","expires_in":3600,"user":{"id":"$user","email":"$email"}}""")
    }
}

private suspend fun awaitProfile(host: DesktopProfileHost, profile: DatabaseProfile) = withTimeout(30_000) {
    host.session.first { it?.profile == profile }!!
}

private suspend fun awaitWindow() = withTimeout(30_000) {
    while (true) {
        val result = CompletableFuture<Boolean>()
        SwingUtilities.invokeLater { result.complete(Window.getWindows().any { it is Frame && it.title == APP_NAME && it.isShowing }) }
        if (result.get()) break
        delay(100)
    }
}

fun main() {
    val home = Files.createTempDirectory("assister-h06-auth-profile-")
    System.setProperty("user.home", home.toString())
    System.setProperty("java.util.prefs.PreferencesFactory", ProfileWindowTestPreferencesFactory::class.java.name)
    val store = FakeStore()
    val transport = FakeTransport()
    val coordinator = CompletableFuture<AccountSessionCoordinator>()
    val exit = CompletableFuture<() -> Unit>()
    try {
        startApplication(
            sessionStore = store,
            authTransport = transport,
            onAccountCoordinatorReady = { coordinator.complete(it) },
            onExitReady = { exit.complete(it) },
            onProfileHostReady = { host ->
                runBlocking { requireNotNull(host.session.value).graph.database.boardDao().upsertMeta("h06-auth-check", "local") }
                Thread({
                    try {
                        runBlocking {
                            val manager = coordinator.get()
                            val a = awaitProfile(host, DatabaseProfile.Cloud(USER_A))
                            withTimeout(30_000) { manager.status.first { it is AccountStatus.SignedIn && it.userId == USER_A } }
                            awaitWindow()
                            check(a.graph.database.boardDao().meta("h06-auth-check") == null)
                            a.graph.database.boardDao().upsertMeta("h06-auth-check", "A")
                            transport.offline = true
                            manager.signOut()
                            check(manager.status.value == AccountStatus.LocalError(AccountError.RemoteSignOutUnavailable))
                            check(store.record == null)
                            transport.offline = false
                            val local = awaitProfile(host, DatabaseProfile.Local)
                            check(local.graph.database.boardDao().meta("h06-auth-check") == "local")
                            manager.signIn("b@example.invalid", "fake-password")
                            val b = awaitProfile(host, DatabaseProfile.Cloud(USER_B))
                            check(b.graph.database.boardDao().meta("h06-auth-check") == null)
                            b.graph.database.boardDao().upsertMeta("h06-auth-check", "B")
                            manager.signOut()
                            manager.signIn("a@example.invalid", "fake-password")
                            val againA = awaitProfile(host, DatabaseProfile.Cloud(USER_A))
                            check(againA.graph.database.boardDao().meta("h06-auth-check") == "A")
                            manager.signOut()
                            check(awaitProfile(host, DatabaseProfile.Local).graph.database.boardDao().meta("h06-auth-check") == "local")
                            println("H06_DESKTOP_RESTORE_SWITCH_OFFLINE_LOGOUT_OK")
                            SwingUtilities.invokeLater { exit.get().invoke() }
                        }
                    } catch (error: Throwable) {
                        error.printStackTrace()
                        kotlin.system.exitProcess(1)
                    }
                }, "h06-auth-profile-check").start()
            },
        )
    } finally { home.toFile().deleteRecursively() }
}
