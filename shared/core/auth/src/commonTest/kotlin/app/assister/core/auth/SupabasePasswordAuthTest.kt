package app.assister.core.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SupabasePasswordAuthTest {
    private class FakeTransport : AuthTransport {
        var response = AuthResponse(500, "")
        var path = ""
        var body: String? = null
        var token: String? = null
        var failure: Exception? = null
        override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
            this.path = path
            this.body = body
            this.token = bearerToken
            failure?.let { throw it }
            return response
        }
    }

    @Test fun registrationUsesOnlyEmailAndPasswordAndHidesDuplicates() = runBlocking {
        val transport = FakeTransport()
        val auth = SupabasePasswordAuth(transport)
        suspend fun register() = auth.register(" user@example.com ", " password ")
        assertEquals(RegistrationResult.InvalidEmail, auth.register("bad@", "password"))
        assertEquals(RegistrationResult.WeakPassword, auth.register("user@example.com", "short"))
        assertEquals("", transport.path)
        transport.response = AuthResponse(200, """{"id":"11111111-aaaa-4aaa-8aaa-111111111111","email":"user@example.com"}""")
        assertEquals(RegistrationResult.CheckEmail, register())
        assertEquals("/auth/v1/signup", transport.path)
        val body = Json.parseToJsonElement(transport.body!!).jsonObject
        assertEquals(setOf("email", "password"), body.keys)
        assertEquals("user@example.com", body["email"]!!.jsonPrimitive.content)
        assertEquals(" password ", body["password"]!!.jsonPrimitive.content)
        assertEquals(null, transport.token)
        for ((code, result) in mapOf(
            "user_already_exists" to RegistrationResult.CheckEmail,
            "weak_password" to RegistrationResult.WeakPassword,
            "signup_disabled" to RegistrationResult.Disabled,
            "email_address_not_authorized" to RegistrationResult.DeliveryFailed,
        )) {
            transport.response = AuthResponse(422, """{"error_code":"$code"}""")
            assertEquals(result, register())
        }
        transport.response = AuthResponse(200, """{"access_token":"unexpected"}""")
        assertEquals(RegistrationResult.InvalidResponse, register())
        transport.response = AuthResponse(429, "")
        assertEquals(RegistrationResult.RateLimited, register())
        transport.failure = IllegalStateException("offline")
        assertEquals(RegistrationResult.Network, register())
    }

    @Test fun signsInExistingUserAndRedactsSecrets() = runBlocking {
        val transport = FakeTransport().apply {
            response = AuthResponse(200, """{"access_token":"access-secret","refresh_token":"refresh-secret","expires_in":3600,"user":{"id":"11111111-aaaa-4aaa-8aaa-111111111111","email":"user@example.com"}}""")
        }
        val result = assertIs<SignInResult.Success>(SupabasePasswordAuth(transport).signIn(" user@example.com ", "p\"ass"))
        assertEquals("/auth/v1/token?grant_type=password", transport.path)
        val body = Json.parseToJsonElement(transport.body!!).jsonObject
        assertEquals("user@example.com", body["email"]!!.jsonPrimitive.content)
        assertEquals("p\"ass", body["password"]!!.jsonPrimitive.content)
        assertEquals("11111111-aaaa-4aaa-8aaa-111111111111", result.session.userId)
        assertEquals("access-secret", result.session.accessToken)
        assertEquals("refresh-secret", result.session.refreshToken)
        assertEquals(3600L, result.session.expiresInSeconds)
        assertFalse(result.toString().contains("secret"))
        assertFalse(transport.response.toString().contains("secret"))
    }

    @Test fun refusesMalformedResponsesAndMapsFailures() = runBlocking {
        val transport = FakeTransport()
        val auth = SupabasePasswordAuth(transport)
        transport.response = AuthResponse(200, """{"access_token":"token","refresh_token":"refresh","expires_in":3600,"user":{"id":"../other","email":"x@example.com"}}""")
        assertEquals(SignInResult.InvalidResponse, auth.signIn("x@example.com", "pass"))
        transport.response = AuthResponse(200, "not-json")
        assertEquals(SignInResult.InvalidResponse, auth.signIn("x@example.com", "pass"))
        transport.response = AuthResponse(400, "")
        assertEquals(SignInResult.InvalidCredentials, auth.signIn("x@example.com", "pass"))
        transport.response = AuthResponse(429, "")
        assertEquals(SignInResult.RateLimited, auth.signIn("x@example.com", "pass"))
        transport.failure = IllegalStateException("sensitive response")
        assertEquals(SignInResult.Unavailable, auth.signIn("x@example.com", "pass"))
        transport.failure = CancellationException("cancel")
        try { auth.signIn("x@example.com", "pass"); error("must propagate cancellation") } catch (_: CancellationException) { }
    }

    @Test fun refreshRotatesTokensWithoutChangingAccount(): Unit = runBlocking {
        val transport = FakeTransport().apply {
            response = AuthResponse(200, """{"access_token":"new-access","refresh_token":"new-refresh","expires_in":3600,"user":{"id":"11111111-aaaa-4aaa-8aaa-111111111111","email":"user@example.com"}}""")
        }
        val auth = SupabasePasswordAuth(transport)
        val result = assertIs<RefreshResult.Success>(auth.refresh("old-refresh", "11111111-aaaa-4aaa-8aaa-111111111111"))
        assertEquals("/auth/v1/token?grant_type=refresh_token", transport.path)
        assertEquals("old-refresh", Json.parseToJsonElement(transport.body!!).jsonObject["refresh_token"]!!.jsonPrimitive.content)
        assertEquals("new-access", result.session.accessToken)
        assertEquals("new-refresh", result.session.refreshToken)
        assertFalse(result.toString().contains("new-refresh"))
        assertEquals(RefreshResult.InvalidResponse, auth.refresh("old-refresh", "22222222-bbbb-4bbb-8bbb-222222222222"))
        assertEquals(RefreshResult.InvalidResponse, auth.refresh("old-refresh", "../bad"))
    }

    @Test fun refreshDistinguishesRevocationFromTemporaryFailure(): Unit = runBlocking {
        val transport = FakeTransport()
        val auth = SupabasePasswordAuth(transport)
        val user = "11111111-aaaa-4aaa-8aaa-111111111111"
        transport.response = AuthResponse(400, """{"error_code":"refresh_token_not_found"}""")
        assertEquals(RefreshResult.SessionExpired, auth.refresh("token", user))
        transport.response = AuthResponse(400, """{"error_code":"refresh_token_already_used"}""")
        assertEquals(RefreshResult.SessionExpired, auth.refresh("token", user))
        transport.response = AuthResponse(400, """{"error_code":"unexpected_failure"}""")
        assertEquals(RefreshResult.Unavailable, auth.refresh("token", user))
        transport.response = AuthResponse(429, "")
        assertEquals(RefreshResult.RateLimited, auth.refresh("token", user))
        transport.failure = IllegalStateException("offline")
        assertEquals(RefreshResult.Unavailable, auth.refresh("token", user))
        transport.failure = CancellationException("cancel")
        try { auth.refresh("token", user); error("must propagate cancellation") } catch (_: CancellationException) { }
    }

    @Test fun logoutTargetsOnlyCurrentSessionAndReportsServerFailure() = runBlocking {
        val transport = FakeTransport().apply { response = AuthResponse(204, "") }
        val auth = SupabasePasswordAuth(transport)
        assertEquals(RemoteSignOutResult.SignedOut, auth.signOut("token"))
        assertEquals("/auth/v1/logout?scope=local", transport.path)
        assertEquals("token", transport.token)
        transport.response = AuthResponse(401, "")
        assertEquals(RemoteSignOutResult.Rejected, auth.signOut("token"))
        transport.failure = IllegalStateException("offline")
        assertEquals(RemoteSignOutResult.Unavailable, auth.signOut("token"))
    }
}
