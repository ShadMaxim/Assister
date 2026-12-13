package app.assister.core.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class AccountSessionCoordinatorTest {
    private val sessionJson = """{"access_token":"access","refresh_token":"refresh","expires_in":3600,"user":{"id":"11111111-aaaa-4aaa-8aaa-111111111111","email":"user@example.com"}}"""

    @Test fun resolvesOnlyOneConfirmedPersonalWorkspace() = runBlocking {
        val id = "22222222-bbbb-4bbb-8bbb-222222222222"
        val row = """{"workspace_id":"$id","time_zone":"Europe/Minsk"}"""
        var response = "[$row]"
        val transport = object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
                assertEquals("/rest/v1/rpc/ensure_personal_workspace", path)
                assertEquals("access", bearerToken)
                assertEquals("""{"p_time_zone":"UTC"}""", body)
                return AuthResponse(200, response)
            }
        }
        val auth = SupabasePasswordAuth(transport) { "UTC" }
        val session = AuthSession("11111111-aaaa-4aaa-8aaa-111111111111", "user@example.com", "access", "refresh", 3600)
        assertEquals(PersonalWorkspace(id, "Europe/Minsk"), auth.personalWorkspace(session))
        response = "[$row,$row]"
        assertEquals(null, auth.personalWorkspace(session))
        response = "[$row]".replace(id, "invalid")
        assertEquals(null, auth.personalWorkspace(session))
    }

    @Test fun loginAndOfflineLogoutSwitchProfilesBeforeAttemptingNetwork(): Unit = runBlocking {
        val events = mutableListOf<String>()
        val transport = object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
                if (path.contains("grant_type")) return AuthResponse(200, sessionJson)
                events += "server-logout"
                error("offline")
            }
        }
        val switcher = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { events += "account:$userId" }
            override suspend fun openLocal() { events += "local" }
        }
        val manager = AccountSessionCoordinator(SupabasePasswordAuth(transport), switcher)
        val account = "11111111-aaaa-4aaa-8aaa-111111111111"
        assertEquals(null, manager.accessTokenFor(account))
        manager.signIn("user@example.com", "pass")
        assertIs<AccountStatus.SignedIn>(manager.status.value)
        assertEquals("access", manager.accessTokenFor(account))
        assertEquals(null, manager.accessTokenFor("22222222-bbbb-4bbb-8bbb-222222222222"))
        manager.signOut()
        assertEquals(null, manager.accessTokenFor(account))
        assertEquals(listOf("account:11111111-aaaa-4aaa-8aaa-111111111111", "local", "server-logout"), events)
        assertEquals(AccountStatus.LocalError(AccountError.RemoteSignOutUnavailable), manager.status.value)
    }

    @Test fun wrongPasswordDoesNotOpenAccount(): Unit = runBlocking {
        var switched = false
        val manager = AccountSessionCoordinator(SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) = AuthResponse(400, "")
        }), object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { switched = true }
            override suspend fun openLocal() { switched = true }
        })
        manager.signIn("user@example.com", "wrong")
        assertEquals(false, switched)
        assertEquals(AccountStatus.LocalError(AccountError.InvalidCredentials), manager.status.value)
    }

    @Test fun cancellationDuringProfileSwitchDoesNotLeaveTransitionHalfFinished(): Unit = runBlocking {
        val opening = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val manager = AccountSessionCoordinator(SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) = AuthResponse(200, sessionJson)
        }), object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { opening.complete(Unit); finish.await() }
            override suspend fun openLocal() = Unit
        })
        val login = async { manager.signIn("user@example.com", "pass") }
        withTimeout(5_000) { opening.await() }
        login.cancel()
        finish.complete(Unit)
        withTimeout(5_000) { login.join() }
        assertIs<AccountStatus.SignedIn>(manager.status.first { it is AccountStatus.SignedIn })
    }
    @Test fun persistedLoginCanBeRestoredAndLogoutClearsBeforeSwitch() = runBlocking {
        val events = mutableListOf<String>()
        val store = object : ProtectedSessionStore {
            var value: String? = null
            override suspend fun read(): ProtectedSessionRead = value?.let { ProtectedSessionRead.Found(it) } ?: ProtectedSessionRead.Missing
            override suspend fun write(value: String): Boolean { events += "save"; this.value = value; return true }
            override suspend fun clear(): Boolean { events += "clear"; value = null; return true }
        }
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) = if (path.contains("grant_type")) AuthResponse(200, sessionJson) else AuthResponse(204, "")
        })
        val profiles = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { events += "account" }
            override suspend fun openLocal() { events += "local" }
        }
        AccountSessionCoordinator(auth, profiles, store) { 5000 }.signIn("user@example.com", "pass")
        assertEquals(listOf("save", "account"), events)
        events.clear()
        val afterRestart = AccountSessionCoordinator(auth, profiles, store) { 6000 }
        afterRestart.restore()
        assertEquals(listOf("save", "account"), events)
        assertIs<AccountStatus.SignedIn>(afterRestart.status.value)
        events.clear()
        afterRestart.signOut()
        assertEquals(listOf("clear", "local"), events)
        assertEquals(AccountStatus.Local, afterRestart.status.value)
        assertEquals(null, store.value)
    }

    @Test fun failedStorageNeverOpensAccountOrPretendsLogoutSucceeded() = runBlocking {
        var failWrite = true
        var failClear = false
        var localOpened = false
        var accountOpened = false
        val store = object : ProtectedSessionStore {
            override suspend fun read(): ProtectedSessionRead = ProtectedSessionRead.Missing
            override suspend fun write(value: String): Boolean = !failWrite
            override suspend fun clear(): Boolean = !failClear
        }
        val auth = SupabasePasswordAuth(object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?) = if (path.contains("grant_type")) AuthResponse(200, sessionJson) else AuthResponse(204, "")
        })
        val profiles = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) { accountOpened = true }
            override suspend fun openLocal() { localOpened = true }
        }
        val manager = AccountSessionCoordinator(auth, profiles, store) { 5000 }
        manager.signIn("user@example.com", "pass")
        assertEquals(false, accountOpened)
        assertEquals(AccountStatus.LocalError(AccountError.SecureStorageUnavailable), manager.status.value)
        failWrite = false
        manager.signIn("user@example.com", "pass")
        assertEquals(true, accountOpened)
        failClear = true
        manager.signOut()
        assertEquals(false, localOpened)
        assertEquals(AccountError.SecureStorageUnavailable, assertIs<AccountStatus.SignedIn>(manager.status.value).error)
    }

}
