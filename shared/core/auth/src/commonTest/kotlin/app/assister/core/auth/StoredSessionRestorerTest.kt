package app.assister.core.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking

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
}
