package app.assister.core.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

class StoredSessionCodecTest {
    private val original = StoredAuthSession(AuthSession("11111111-aaaa-4aaa-8aaa-111111111111", "user@example.com", "access-secret", "refresh-secret", 3600), 1800000000)

    @Test fun roundTripPreservesIdentityTokensAndExpiryWithoutLoggingSecrets() {
        val encoded = StoredSessionCodec.encode(original)
        val result = assertIs<SessionDecodeResult.Valid>(StoredSessionCodec.decode(encoded))
        assertEquals(original.session.userId, result.value.session.userId)
        assertEquals(original.session.email, result.value.session.email)
        assertEquals(original.session.accessToken, result.value.session.accessToken)
        assertEquals(original.session.refreshToken, result.value.session.refreshToken)
        assertEquals(original.expiresAtEpochSeconds, result.value.expiresAtEpochSeconds)
        assertFalse(result.toString().contains("secret"))
        assertFalse(ProtectedSessionRead.Found(encoded).toString().contains("secret"))
    }

    @Test fun rejectsCorruptIdentityMissingSecretsAndFutureVersion() {
        val encoded = StoredSessionCodec.encode(original)
        assertEquals(SessionDecodeResult.Corrupt, StoredSessionCodec.decode(encoded.replace(original.session.userId, "../unsafe")))
        assertEquals(SessionDecodeResult.Corrupt, StoredSessionCodec.decode(encoded.replace("refresh-secret", "")))
        assertEquals(SessionDecodeResult.UnsupportedVersion, StoredSessionCodec.decode(encoded.replace("\"version\":1", "\"version\":2")))
        assertEquals(SessionDecodeResult.Corrupt, StoredSessionCodec.decode("{"))
        assertEquals(SessionDecodeResult.Corrupt, StoredSessionCodec.decode("x".repeat(131073)))
    }
}
