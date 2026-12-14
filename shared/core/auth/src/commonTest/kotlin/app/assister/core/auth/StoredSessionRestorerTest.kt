package app.assister.core.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class StoredSessionRestorerTest {
    private val id = "11111111-aaaa-4aaa-8aaa-111111111111"
    private val initial = StoredSessionCodec.encode(StoredAuthSession(AuthSession(id, "user@example.com", "old-access", "old-refresh", 3600), 4000))
    private val success = AuthResponse(200, """{"access_token":"new-access","refresh_token":"new-refresh","expires_in":3600,"user":{"id":"11111111-aaaa-4aaa-8aaa-111111111111","email":"user@example.com"}}""")

    private class Store(var value: String?) : ProtectedSessionStore {
        var unavailable = false
        var failWrite = false
        var writes = 0
        var clears = 0
        override suspend fun read(): ProtectedSessionRead = when {
            unavailable -> ProtectedSessionRead.Unavailable
            value == null -> ProtectedSessionRead.Missing
            else -> ProtectedSessionRead.Found(value!!)
        }
        override suspend fun write(value: String): Boolean { writes++; if (failWrite) return false; this.value = value; return true }
        override suspend fun clear(): Boolean { clears++; value = null; return true }
    }
    private class Transport(var response: AuthResponse) : AuthTransport {
        var calls = 0
        override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse { calls++; return response }
    }

    @Test fun rotatedTokensArePersistedBeforeSessionIsReturned() = runBlocking {
        val store = Store(initial)
        val transport = Transport(success)
        val result = assertIs<SessionRestoreResult.Restored>(StoredSessionRestorer(store, SupabasePasswordAuth(transport)) { 5000 }.restore())
        val saved = assertIs<SessionDecodeResult.Valid>(StoredSessionCodec.decode(store.value!!)).value
        assertEquals("new-refresh", saved.session.refreshToken)
        assertEquals(8600L, saved.expiresAtEpochSeconds)
        assertEquals("new-access", result.session.accessToken)
        assertFalse(result.toString().contains("new-access"))
        assertEquals(1, store.writes)
    }

    @Test fun failuresNeverEraseStoredSessionOrOpenAccount() = runBlocking {
        val store = Store(initial)
        val transport = Transport(AuthResponse(503, ""))
        val restorer = StoredSessionRestorer(store, SupabasePasswordAuth(transport)) { 5000 }
        assertEquals(SessionRestoreResult.NetworkUnavailable, restorer.restore())
        transport.response = AuthResponse(400, """{"error_code":"session_expired"}""")
        assertEquals(SessionRestoreResult.Expired, restorer.restore())
        transport.response = AuthResponse(429, "")
        assertEquals(SessionRestoreResult.RateLimited, restorer.restore())
        transport.response = success
        store.failWrite = true
        assertEquals(SessionRestoreResult.StorageUnavailable, restorer.restore())
        assertEquals(initial, store.value)
        assertEquals(0, store.clears)
    }

    @Test fun damagedOrUnavailableStorageDoesNotContactServer() = runBlocking {
        val store = Store(null)
        val transport = Transport(success)
        val restorer = StoredSessionRestorer(store, SupabasePasswordAuth(transport)) { 5000 }
        assertEquals(SessionRestoreResult.Missing, restorer.restore())
        store.unavailable = true
        assertEquals(SessionRestoreResult.StorageUnavailable, restorer.restore())
        store.unavailable = false
        store.value = "invalid"
        assertEquals(SessionRestoreResult.Corrupt, restorer.restore())
        store.value = """{"version":2}"""
        assertEquals(SessionRestoreResult.UnsupportedVersion, restorer.restore())
        assertEquals(0, transport.calls)
        assertEquals(0, store.clears)
    }

    @Test fun diagnosticsHideBothTokensAndResponseBody() {
        val decoded = assertIs<SessionDecodeResult.Valid>(StoredSessionCodec.decode(initial))
        val session = decoded.value.session
        val diagnostics = listOf(
            ProtectedSessionRead.Found(initial), decoded, decoded.value, session,
            SignInResult.Success(session), RefreshResult.Success(session), SessionRestoreResult.Restored(session),
            AuthResponse(400, "marker-password $initial"),
        ).joinToString()
        for (marker in listOf("old-access", "old-refresh", "marker-password")) {
            assertFalse(marker in diagnostics)
        }
    }

    @Test fun storageExceptionsDoNotEscapeOrExposeSecrets() = runBlocking {
        var failRead = true
        val store = object : ProtectedSessionStore {
            override suspend fun read(): ProtectedSessionRead {
                if (failRead) error("marker-access")
                return ProtectedSessionRead.Found(initial)
            }
            override suspend fun write(value: String): Boolean = error("marker-refresh")
            override suspend fun clear(): Boolean = error("Unexpected clear")
        }
        val transport = Transport(success)
        val restorer = StoredSessionRestorer(store, SupabasePasswordAuth(transport)) { 5000 }
        assertEquals(SessionRestoreResult.StorageUnavailable, restorer.restore())
        assertEquals(0, transport.calls)
        failRead = false
        assertEquals(SessionRestoreResult.StorageUnavailable, restorer.restore())
        assertEquals(1, transport.calls)
    }

    @Test fun concurrentRestoreAndCancellationFinishOnlyOneRotation() = runBlocking {
        val store = Store(initial)
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var calls = 0
        var opened = 0
        val transport = object : AuthTransport {
            override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
                if (!path.contains("refresh_token")) return AuthResponse(200, "[]")
                calls++
                started.complete(Unit)
                finish.await()
                return success
            }
        }
        val profiles = object : AccountProfileSwitcher {
            override suspend fun openAccount(userId: String, workspace: PersonalWorkspace?) {
                check(store.writes == 1)
                opened++
            }
            override suspend fun openLocal() = Unit
        }
        val coordinator = AccountSessionCoordinator(SupabasePasswordAuth(transport), profiles, store) { 5000 }
        withTimeout(5000) {
            val first = async { coordinator.restore() }
            started.await()
            val second = async { coordinator.restore() }
            first.cancel()
            finish.complete(Unit)
            first.join()
            second.await()
        }
        assertEquals(1, calls)
        assertEquals(1, store.writes)
        assertEquals(1, opened)
        assertEquals("new-access", coordinator.accessTokenFor(id))
    }
}
