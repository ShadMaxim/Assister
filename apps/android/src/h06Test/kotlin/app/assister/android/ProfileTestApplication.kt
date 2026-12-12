package app.assister.android

import app.assister.core.auth.AndroidProtectedSessionStore
import app.assister.core.auth.AuthResponse
import app.assister.core.auth.AuthTransport
import app.assister.core.auth.ProtectedSessionStore

/** Используется только отдельным тестовым пакетом; сеть и реальные аккаунты не затрагиваются. */
class ProfileTestApplication : AssisterApplication() {
    override fun createSessionStore(): ProtectedSessionStore = AndroidProtectedSessionStore(this)
    override fun createAuthTransport(): AuthTransport = object : AuthTransport {
        override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
            if (path.contains("logout")) return AuthResponse(204, "")
            val b = body?.contains("b@example.invalid") == true || body?.contains("fake-refresh-b") == true
            val id = if (b) "22222222-bbbb-4bbb-8bbb-222222222222" else "11111111-aaaa-4aaa-8aaa-111111111111"
            val letter = if (b) "b" else "a"
            return AuthResponse(200, """{"access_token":"fake-access-$letter","refresh_token":"fake-refresh-$letter","expires_in":3600,"user":{"id":"$id","email":"$letter@example.invalid"}}""")
        }
    }
}
