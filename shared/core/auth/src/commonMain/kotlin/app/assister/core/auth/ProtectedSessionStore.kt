package app.assister.core.auth

import app.assister.core.platform.cloudProfileDirectoryName
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Платформа хранит один непрозрачный секрет в Keychain/Keystore; обычные файлы не подходят. */
interface ProtectedSessionStore {
    suspend fun read(): ProtectedSessionRead
    suspend fun write(value: String): Boolean
    suspend fun clear(): Boolean
}

sealed interface ProtectedSessionRead {
    data object Missing : ProtectedSessionRead
    data object Unavailable : ProtectedSessionRead
    class Found(val value: String) : ProtectedSessionRead {
        override fun toString(): String = "Found([REDACTED])"
    }
}

/** В журнал не выводятся email и токены. Пароль никогда не входит в эту запись. */
class StoredAuthSession(val session: AuthSession, val expiresAtEpochSeconds: Long) {
    override fun toString(): String = "StoredAuthSession([REDACTED])"
}

sealed interface SessionDecodeResult {
    class Valid(val value: StoredAuthSession) : SessionDecodeResult {
        override fun toString(): String = "Valid([REDACTED])"
    }
    data object Corrupt : SessionDecodeResult
    data object UnsupportedVersion : SessionDecodeResult
}

/** Кодирование предназначено только для передачи в защищённое хранилище. */
object StoredSessionCodec {
    private const val VERSION = 1
    private const val MAX_CHARACTERS = 131_072
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(value: StoredAuthSession): String {
        require(value.expiresAtEpochSeconds > 0)
        cloudProfileDirectoryName(value.session.userId)
        require(value.session.email.isNotBlank() && value.session.accessToken.isNotBlank() && value.session.refreshToken.isNotBlank())
        require(value.session.expiresInSeconds > 0)
        return buildJsonObject {
            put("version", VERSION)
            put("user_id", value.session.userId)
            put("email", value.session.email)
            put("access_token", value.session.accessToken)
            put("refresh_token", value.session.refreshToken)
            put("expires_in", value.session.expiresInSeconds)
            put("expires_at", value.expiresAtEpochSeconds)
        }.toString().also { require(it.length <= MAX_CHARACTERS) }
    }

    fun decode(encoded: String): SessionDecodeResult {
        if (encoded.length > MAX_CHARACTERS) return SessionDecodeResult.Corrupt
        return try {
            val root = json.parseToJsonElement(encoded).jsonObject
            val version = (root["version"] as? JsonPrimitive)?.intOrNull ?: return SessionDecodeResult.Corrupt
            if (version != VERSION) return SessionDecodeResult.UnsupportedVersion
            fun string(key: String): String? = (root[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
            val id = cloudProfileDirectoryName(string("user_id") ?: return SessionDecodeResult.Corrupt)
            val email = string("email") ?: return SessionDecodeResult.Corrupt
            val access = string("access_token") ?: return SessionDecodeResult.Corrupt
            val refresh = string("refresh_token") ?: return SessionDecodeResult.Corrupt
            val expiresIn = (root["expires_in"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: return SessionDecodeResult.Corrupt
            val expiresAt = (root["expires_at"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: return SessionDecodeResult.Corrupt
            SessionDecodeResult.Valid(StoredAuthSession(AuthSession(id, email, access, refresh, expiresIn), expiresAt))
        } catch (_: Exception) {
            SessionDecodeResult.Corrupt
        }
    }
}
