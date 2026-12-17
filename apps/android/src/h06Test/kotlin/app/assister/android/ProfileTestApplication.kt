package app.assister.android

import app.assister.core.auth.AndroidProtectedSessionStore
import app.assister.core.auth.AuthResponse
import app.assister.core.auth.AuthTransport
import app.assister.core.auth.ProtectedSessionStore

/** Используется только отдельным тестовым пакетом; сеть и реальные аккаунты не затрагиваются. */
class ProfileTestApplication : AssisterApplication() {
    override val transport = TestSyncTransport(this)
    var recoveryUsed = false
    var passwordChanged = false
    var recoveryClosed = false
    var registrationRequests = 0
    var awaitingConfirmation = false
    var globalRequests = 0
    var offlineLogout = false
    var loseDeletionResponse = false
    var expireDeletion = false

    override fun createSessionStore(): ProtectedSessionStore = AndroidProtectedSessionStore(this)
    var codeRequests = 0
    override fun createAuthTransport(): AuthTransport = object : app.assister.core.auth.EmailCodeTestTransport {
        override suspend fun updatePassword(body: String, bearerToken: String): AuthResponse {
            check(recoveryUsed && bearerToken == "fake-recovery")
            check(org.json.JSONObject(body).getString("password") == "test-new-password")
            passwordChanged = true
            return AuthResponse(200, """{"id":"11111111-aaaa-4aaa-8aaa-111111111111"}""")
        }

        override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
            if (path.endsWith("grant_type=refresh_token") &&
                getSharedPreferences("rem01", MODE_PRIVATE).getBoolean("checkNetwork", false) &&
                getSystemService(android.net.ConnectivityManager::class.java).activeNetwork == null
            ) {
                android.util.Log.i("H06Test", "REM01_REFRESH_OFFLINE")
                throw java.net.UnknownHostException("REM01: offline")
            }
            if (path == "/auth/v1/otp") {
                check(bearerToken == null && !org.json.JSONObject(body!!).getBoolean("create_user"))
                codeRequests++
                kotlinx.coroutines.delay(100)
                return AuthResponse(200, "{}")
            }
            if (path == "/auth/v1/recover") {
                check(body?.contains("a@example.invalid") == true && bearerToken == null)
                return AuthResponse(200, "{}")
            }
            if (path == "/auth/v1/verify") {
                if (recoveryUsed) return AuthResponse(403, """{"error_code":"otp_expired"}""")
                check(body?.contains("token_hash") == true)
                recoveryUsed = true
                return AuthResponse(200, """{"access_token":"fake-recovery","refresh_token":"fake-refresh","expires_in":3600,"user":{"id":"11111111-aaaa-4aaa-8aaa-111111111111","email":"a@example.invalid"}}""")
            }
            if (path == "/auth/v1/logout?scope=local" && bearerToken == "fake-recovery") recoveryClosed = true
            if (passwordChanged && path.contains("grant_type=password") && body?.contains("test-new-password") != true) {
                return AuthResponse(400, """{"error_code":"invalid_credentials"}""")
            }
            if (path == "/auth/v1/signup") {
                check(bearerToken == null && body?.contains("a@example.invalid") == true)
                registrationRequests++
                kotlinx.coroutines.delay(100)
                awaitingConfirmation = true
                return AuthResponse(200, """{"id":"11111111-aaaa-4aaa-8aaa-111111111111","email":"a@example.invalid"}""")
            }
            if (awaitingConfirmation && path.contains("grant_type=password")) {
                return AuthResponse(400, """{"error_code":"email_not_confirmed"}""")
            }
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
