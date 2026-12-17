package app.assister.desktop

import app.assister.core.auth.AuthResponse
import app.assister.core.auth.VerifiableEmailCodeTestTransport
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

/** Only the isolated desktopTest launcher uses these synthetic credentials. */
internal class DesktopEmailCodeTransport : VerifiableEmailCodeTestTransport {
    private val requested = mutableSetOf<String>()
    private var workspace: UUID? = null
    var checks = 0
        private set

    override suspend fun post(path: String, body: String?, bearerToken: String?): AuthResponse {
        delay(150)
        val data = body?.let { Json.parseToJsonElement(it).jsonObject }
        val email = data?.get("email")?.jsonPrimitive?.content?.lowercase()
        return when (path) {
            "/auth/v1/otp" -> when (email) {
                "offline@example.invalid" -> error("Offline")
                "limit@example.invalid" -> AuthResponse(429, "", 90)
                "fail@example.invalid" -> AuthResponse(500, "")
                else -> {
                    requested.add(requireNotNull(email))
                    AuthResponse(200, "{}")
                }
            }
            "/auth/v1/verify" -> {
                checks++
                val token = data?.get("token")?.jsonPrimitive?.content
                if (email == null || email !in requested || token == "000000") {
                    requested.remove(email)
                    return AuthResponse(403, """{"error_code":"otp_expired"}""")
                }
                if (token != "123456" || data["type"]?.jsonPrimitive?.content != "email") {
                    return AuthResponse(400, """{"error_code":"invalid_otp"}""")
                }
                requested.clear()
                val id = UUID.nameUUIDFromBytes("h04:$email".encodeToByteArray())
                workspace = UUID.nameUUIDFromBytes("space:$id".encodeToByteArray())
                val session = buildJsonObject {
                    put("access_token", "test-access")
                    put("refresh_token", "test-refresh")
                    put("expires_in", 3600)
                    putJsonObject("user") {
                        put("id", id.toString())
                        put("email", requireNotNull(email))
                    }
                }
                AuthResponse(200, session.toString())
            }
            "/rest/v1/rpc/ensure_personal_workspace" -> {
                check(bearerToken == "test-access")
                AuthResponse(200, """[{"workspace_id":"$workspace","time_zone":"Europe/Minsk"}]""")
            }
            "/auth/v1/logout?scope=local" -> AuthResponse(204, "")
            else -> AuthResponse(503, "")
        }
    }
}
