package app.assister.core.auth

import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*

class PasswordRecoveryTest {
    private val hash = "abc123".repeat(10)
    private val email = "test@example.org"
    private val link = AssisterAuthConfig.PROJECT_URL + "/auth/v1/verify?token=$hash&type=recovery&redirect_to=https%3A%2F%2Fexample.org"
    private val reset = RecoveryAction.Reset(email, link, "new-password")
    private val userId = "11111111-aaaa-4aaa-8aaa-111111111111"

    private inner class Server : AuthTransport {
        var requests = 0
        var verified = false
        var updates = 0
        var closed = 0
        var fail = false
        var response = AuthResponse(200, """{"id":"$userId"}""")
        var delivery = AuthResponse(200, "{}")
        override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
            requests++
            return when (path) {
                "/auth/v1/recover" -> {
                    assertNull(bearerToken)
                    assertEquals("""{"email":"$email"}""", body)
                    delivery
                }
                "/auth/v1/verify" -> {
                    assertNull(bearerToken)
                    assertEquals("""{"type":"recovery","token_hash":"$hash"}""", body)
                    if (verified) return AuthResponse(403, """{"error_code":"otp_expired"}""")
                    verified = true
                    AuthResponse(200, """{"access_token":"temporary","refresh_token":"refresh","expires_in":3600,"user":{"id":"$userId","email":"$email"}}""")
                }
                "/auth/v1/logout?scope=local" -> {
                    assertEquals("temporary", bearerToken)
                    closed++
                    AuthResponse(204, "")
                }
                else -> fail("Unexpected endpoint")
            }
        }

        override suspend fun updatePassword(body: String, bearerToken: String): AuthResponse {
            assertEquals("temporary", bearerToken)
            assertEquals("new-password", Json.parseToJsonElement(body).jsonObject["password"]?.jsonPrimitive?.content)
            updates++
            if (fail) error("response lost")
            return response
        }
    }

    @Test fun onlyAcceptsRecoveryLinksFromThisProject() = runBlocking {
        val server = Server()
        val auth = SupabasePasswordAuth(server)
        for (invalid in listOf(
            link.replace("https:", "http:"), link.replace(".co/", ".co.example.org/"),
            link.replace("recovery", "signup"), link + "&token=$hash", link + "#access_token=other",
            link.replace(hash, ""), link.replace("/verify", "/other"), link + "&type=recovery",
        )) {
            assertEquals(AccountStatus.LocalError(AccountError.InvalidRecovery),
                auth.recover(RecoveryAction.Reset(email, invalid, "new-password")))
        }
        assertEquals(0, server.requests)
        assertFalse(reset.toString().contains(hash))
        assertFalse(reset.toString().contains("new-password"))
    }

    @Test fun handlesRepeatedLinkAndUnknownUser() = runBlocking {
        val server = Server()
        val auth = SupabasePasswordAuth(server)
        val request = RecoveryAction.Request(email)
        assertEquals(AccountStatus.Recovery(email), auth.recover(request))
        server.delivery = AuthResponse(404, """{"error_code":"user_not_found"}""")
        assertEquals(AccountStatus.Recovery(email), auth.recover(request))
        server.delivery = AuthResponse(429, "")
        assertEquals(AccountStatus.LocalError(AccountError.RateLimited), auth.recover(request))
        assertEquals(AccountStatus.Recovery(email, true), auth.recover(reset))
        assertEquals(AccountStatus.LocalError(AccountError.ExpiredRecovery), auth.recover(reset))
        assertEquals(1, server.updates)
        assertEquals(1, server.closed)
    }

    @Test fun wrongOwnerAndUncertainUpdateNeverOpenAProfile() = runBlocking {
        val server = Server()
        val auth = SupabasePasswordAuth(server)
        val other = RecoveryAction.Reset("another@example.org", link, "new-password")
        assertEquals(AccountStatus.LocalError(AccountError.InvalidRecovery), auth.recover(other))
        assertEquals(0, server.updates)
        server.verified = false
        server.fail = true
        assertEquals(AccountStatus.LocalError(AccountError.RecoveryUnknown), auth.recover(reset))
        server.verified = false
        server.fail = false
        server.response = AuthResponse(422, """{"error_code":"same_password"}""")
        assertEquals(AccountStatus.LocalError(AccountError.RecoveryPasswordRejected), auth.recover(reset))
        assertEquals(3, server.closed)
    }
}
