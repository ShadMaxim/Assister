package app.assister.core.auth

import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*

@OptIn(ExperimentalCoroutinesApi::class)
class EmailCodeTest {
    private class Fake : EmailCodeTestTransport {
        var calls = 0
        var result = AuthResponse(200, "{}")
        var offline = false
        override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
            assertEquals("/auth/v1/otp", path)
            assertNull(bearerToken)
            val payload = Json.parseToJsonElement(requireNotNull(body)).jsonObject
            assertEquals(setOf("email", "create_user"), payload.keys)
            assertFalse(payload.getValue("create_user").jsonPrimitive.boolean)
            assertTrue(payload.getValue("email").jsonPrimitive.content.startsWith("test"))
            calls++
            delay(10)
            if (offline) error("offline")
            return result
        }
    }

    @Test fun countdownSurvivesAddressChangesAndExpires() = runTest {
        val fake = Fake()
        val codes = EmailCodeRequests(fake, backgroundScope, testScheduler.timeSource)
        val email = "test@example.org"
        val first = launch { codes.request(" $email ") }
        runCurrent()
        assertTrue(codes.state.value.sending)
        codes.request(email)
        first.join()
        assertEquals(1, fake.calls)
        assertEquals(60, codes.state.value.retrySeconds)
        advanceTimeBy(10_001)
        assertEquals(50, codes.state.value.retrySeconds)
        codes.request("test2@example.org")
        codes.request(email.uppercase())
        assertEquals(2, fake.calls)
        assertEquals(50, codes.state.value.retrySeconds)
        advanceTimeBy(50_001)
        assertEquals(0, codes.state.value.retrySeconds)
        codes.request(email)
        assertEquals(3, fake.calls)
        assertEquals(60, codes.state.value.retrySeconds)
        advanceTimeBy(3_600_001)
        assertTrue(codes.state.value.expired)
    }

    @Test fun validatesAndRespectsServerDelay() = runTest {
        val fake = Fake()
        val codes = EmailCodeRequests(fake, backgroundScope, testScheduler.timeSource)
        codes.request("bad@")
        assertEquals(EmailCodeError.InvalidEmail, codes.state.value.error)
        assertEquals(0, fake.calls)
        val email = "test@example.org"
        fake.offline = true
        codes.request(email)
        assertEquals(EmailCodeError.Network, codes.state.value.error)
        fake.offline = false
        fake.result = AuthResponse(500, "")
        codes.request(email)
        assertEquals(EmailCodeError.Delivery, codes.state.value.error)
        fake.result = AuthResponse(429, "", 90)
        codes.request(email)
        assertEquals(EmailCodeError.RateLimited, codes.state.value.error)
        assertEquals(90, codes.state.value.retrySeconds)
        advanceTimeBy(60_001)
        codes.request(email)
        assertEquals(30, codes.state.value.retrySeconds)
        assertEquals(3, fake.calls)
    }
}
