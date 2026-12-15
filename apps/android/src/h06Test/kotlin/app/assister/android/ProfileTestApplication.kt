package app.assister.android

import app.assister.core.auth.AndroidProtectedSessionStore
import app.assister.core.auth.AuthResponse
import app.assister.core.auth.AuthTransport
import app.assister.core.auth.ProtectedSessionStore

/** Используется только отдельным тестовым пакетом; сеть и реальные аккаунты не затрагиваются. */
class ProfileTestApplication : AssisterApplication() {
    var globalRequests = 0
    var offlineLogout = false
    var loseDeletionResponse = false
    var expireDeletion = false

    override fun createSessionStore(): ProtectedSessionStore = AndroidProtectedSessionStore(this)
    override fun createAuthTransport(): AuthTransport = object : AuthTransport {
        override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
            if (path == "/auth/v1/logout?scope=global") globalRequests++
            if (path.contains("logout")) return AuthResponse(if (offlineLogout) 503 else 204, "")
            if (path.endsWith("/delete-account")) {
                val ticket = "44444444-aaaa-4aaa-8aaa-111111111111"
                val result = when {
                    body?.contains("prepare") == true -> ticket
                    body?.contains(ticket) != true -> return AuthResponse(400, "")
                    expireDeletion -> "cancelled"
                    loseDeletionResponse -> return AuthResponse(503, "")
                    else -> "deleted"
                }
                return AuthResponse(200, """{"result":"$result"}""")
            }
            val b = bearerToken == "fake-access-b" || body?.contains("b@example.invalid") == true || body?.contains("fake-refresh-b") == true
            val id = if (b) "22222222-bbbb-4bbb-8bbb-222222222222" else "11111111-aaaa-4aaa-8aaa-111111111111"
            val letter = if (b) "b" else "a"
            if (path.endsWith("/ensure_personal_workspace")) {
                return AuthResponse(200, """[{"workspace_id":"$id","time_zone":"Europe/Minsk"}]""")
            }
            return AuthResponse(200, """{"access_token":"fake-access-$letter","refresh_token":"fake-refresh-$letter","expires_in":3600,"user":{"id":"$id","email":"$letter@example.invalid"}}""")
        }
    }
}
