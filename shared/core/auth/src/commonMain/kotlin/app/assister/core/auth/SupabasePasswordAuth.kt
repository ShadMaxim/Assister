package app.assister.core.auth

import app.assister.core.platform.cloudProfileDirectoryName
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Секреты не включаются в toString и не сохраняются самим клиентом. */
class AuthSession(
    val userId: String,
    val email: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
) {
    override fun toString(): String = "AuthSession(userId=$userId, credentials=[REDACTED])"
}

sealed interface SignInResult {
    class Success(val session: AuthSession) : SignInResult {
        override fun toString(): String = "Success(${session})"
    }
    data object EmailUnconfirmed : SignInResult
    data object InvalidCredentials : SignInResult
    data object RateLimited : SignInResult
    data object Unavailable : SignInResult
    data object InvalidResponse : SignInResult
}

enum class SignOutScope(val wire: String) { Local("local"), Global("global") }
enum class RemoteSignOutResult { SignedOut, Rejected, Unavailable }

sealed interface RefreshResult {
    class Success(val session: AuthSession) : RefreshResult {
        override fun toString(): String = "Success(${session})"
    }
    data object SessionExpired : RefreshResult
    data object RateLimited : RefreshResult
    data object Unavailable : RefreshResult
    data object InvalidResponse : RefreshResult
}

/** Ответы и заголовки могут содержать секреты; транспорт не должен писать их в журнал. */
interface AuthTransport {
    suspend fun updatePassword(body: String, bearerToken: String): AuthResponse =
        error("Password updates unavailable")
    suspend fun post(path: String, body: String?, bearerToken: String? = null): AuthResponse
}

class AuthResponse(val status: Int, val body: String, val retryAfterSeconds: Int? = null) {
    override fun toString(): String = "AuthResponse(status=$status, body=[REDACTED])"
}

internal enum class RegistrationResult {
    CheckEmail, InvalidEmail, WeakPassword, Disabled, RateLimited, DeliveryFailed, Network, InvalidResponse
}

fun validRegistrationEmail(value: String): Boolean {
    val email = value.trim()
    val domain = email.substringAfter('@', "")
    return email.length <= 254 && email.indexOf('@') > 0 && '@' !in domain &&
        '.' in domain && domain.split('.').none { it.isEmpty() } && email.none { it.isWhitespace() }
}

/** Регистрация не открывает профиль. Сессию получаем при отдельном входе. */
class SupabasePasswordAuth(
    private val transport: AuthTransport,
    private val initialZone: (() -> String)? = null,
) {
    /** H02 is independent of the upload transport. Offline edits can wait for the next login. */
    @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
    internal suspend fun personalWorkspace(session: AuthSession): PersonalWorkspace? {
        val zone = initialZone ?: return null
        return try {
            val body = buildJsonObject { put("p_time_zone", zone()) }
            val response = transport.post(WORKSPACE_RPC, body.toString(), session.accessToken)
            if (response.status != 200) return null
            val rows = json.parseToJsonElement(response.body) as? kotlinx.serialization.json.JsonArray
            val row = rows?.singleOrNull()?.jsonObject ?: return null
            val id = kotlin.uuid.Uuid.parse(row.string("workspace_id") ?: return null)
            val name = row.string("time_zone")?.takeIf { it.isNotBlank() } ?: return null
            PersonalWorkspace(id.toString(), name)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private val json = Json { ignoreUnknownKeys = true }

    internal suspend fun deletion(action: String, ticket: String? = null, token: String? = null): String? {
        val body = buildJsonObject {
            put("action", action)
            if (ticket != null) put("ticket", ticket)
        }
        return try {
            val reply = transport.post(DELETE_ACCOUNT, body.toString(), token)
            when (reply.status) {
                200 -> json.parseToJsonElement(reply.body).jsonObject.string("result")
                401, 403 -> "invalid"
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal suspend fun recover(action: RecoveryAction) = PasswordRecovery(transport, this).execute(action)

    internal fun errorCode(response: AuthResponse): String? = try {
        json.parseToJsonElement(response.body).jsonObject.string("error_code")
    } catch (_: IllegalArgumentException) { null }

    internal suspend fun register(email: String, password: String): RegistrationResult {
        if (!validRegistrationEmail(email)) return RegistrationResult.InvalidEmail
        if (password.length < 8) return RegistrationResult.WeakPassword
        val body = buildJsonObject { put("email", email.trim()); put("password", password) }
        val response = try {
            transport.post("/auth/v1/signup", body.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return RegistrationResult.Network
        }
        if (response.status == 429) return RegistrationResult.RateLimited
        if (response.status !in 200..299) return when (errorCode(response)) {
            "user_already_exists", "email_exists" -> RegistrationResult.CheckEmail
            "email_address_invalid", "validation_failed" -> RegistrationResult.InvalidEmail
            "weak_password" -> RegistrationResult.WeakPassword
            "signup_disabled", "email_provider_disabled" -> RegistrationResult.Disabled
            "over_email_send_rate_limit", "over_request_rate_limit" -> RegistrationResult.RateLimited
            "email_address_not_authorized", "unexpected_failure" -> RegistrationResult.DeliveryFailed
            else -> if (response.status >= 500) RegistrationResult.Network else RegistrationResult.InvalidResponse
        }
        val user = try { json.parseToJsonElement(response.body) as? JsonObject } catch (_: IllegalArgumentException) { null }
        if (user == null || user.string("id")?.let { runCatching { cloudProfileDirectoryName(it) }.isSuccess } != true ||
            !user.string("email").equals(email.trim(), ignoreCase = true) || user.string("access_token") != null
        ) return RegistrationResult.InvalidResponse
        return RegistrationResult.CheckEmail
    }

    internal suspend fun verifyEmailCode(email: String, code: String, accept: suspend (AuthSession) -> Unit): CodeOutcome {
        if (transport !is VerifiableEmailCodeTestTransport) return CodeOutcome.Refused(EmailCodeError.InvalidResponse)
        val payload = buildJsonObject {
            put("email", email)
            put("type", "email")
            put("token", code)
        }
        val response = try {
            transport.post("/auth/v1/verify", payload.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return CodeOutcome.Refused(EmailCodeError.Network)
        }
        if (response.status == 429) return CodeOutcome.Refused(EmailCodeError.RateLimited)
        if (response.status >= 500) return CodeOutcome.Refused(EmailCodeError.Network)
        if (response.status !in 200..299) {
            return if (errorCode(response) == "otp_expired") CodeOutcome.Expired
            else CodeOutcome.Refused(EmailCodeError.Incorrect)
        }
        val session = (parseSession(response.body) as? SignInResult.Success)?.session
            ?: return CodeOutcome.Refused(EmailCodeError.InvalidResponse)
        if (!session.email.equals(email, true)) {
            signOut(session.accessToken)
            return CodeOutcome.Refused(EmailCodeError.InvalidResponse)
        }
        accept(session)
        return CodeOutcome.Accepted
    }

    suspend fun signIn(email: String, password: String): SignInResult {
        if (email.isBlank() || password.isEmpty()) return SignInResult.InvalidCredentials
        val body = buildJsonObject { put("email", email.trim()); put("password", password) }.toString()
        val response = try {
            transport.post("/auth/v1/token?grant_type=password", body)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return SignInResult.Unavailable
        }
        return when (response.status) {
            in 200..299 -> parseSession(response.body)
            400, 401, 403, 422 -> if (errorCode(response) == "email_not_confirmed") {
                SignInResult.EmailUnconfirmed
            } else SignInResult.InvalidCredentials
            429 -> SignInResult.RateLimited
            else -> SignInResult.Unavailable
        }
    }

    /** Обновляет сессию только того аккаунта, для которого был получен старый токен. */
    suspend fun refresh(refreshToken: String, expectedUserId: String): RefreshResult {
        if (refreshToken.isBlank()) return RefreshResult.SessionExpired
        val expected = try {
            cloudProfileDirectoryName(expectedUserId)
        } catch (_: IllegalArgumentException) {
            return RefreshResult.InvalidResponse
        }
        val body = buildJsonObject { put("refresh_token", refreshToken) }.toString()
        val response = try {
            transport.post("/auth/v1/token?grant_type=refresh_token", body)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return RefreshResult.Unavailable
        }
        if (response.status in 200..299) {
            val parsed = parseSession(response.body)
            if (parsed !is SignInResult.Success || parsed.session.userId != expected) return RefreshResult.InvalidResponse
            return RefreshResult.Success(parsed.session)
        }
        if (response.status == 429) return RefreshResult.RateLimited
        // Только документированные коды окончательного отказа закрывают сессию.
        val code = try { json.parseToJsonElement(response.body).jsonObject.string("error_code") } catch (_: Exception) { null }
        return if (response.status in 400..499 && code in setOf(
            "refresh_token_not_found", "refresh_token_already_used", "session_expired", "session_not_found", "user_not_found", "user_banned",
        )) RefreshResult.SessionExpired else RefreshResult.Unavailable
    }

    suspend fun signOut(accessToken: String, scope: SignOutScope = SignOutScope.Local): RemoteSignOutResult {
        if (accessToken.isBlank()) return RemoteSignOutResult.Unavailable
        return try {
            val response = transport.post("/auth/v1/logout?scope=${scope.wire}", null, accessToken)
            if (response.status in 200..299) {
                RemoteSignOutResult.SignedOut
            } else if (response.status in 400..499) RemoteSignOutResult.Rejected else RemoteSignOutResult.Unavailable
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            RemoteSignOutResult.Unavailable
        }
    }

    internal val googleTest get() = transport as? GoogleTestTransport

    internal fun parseSession(body: String): SignInResult {
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            val user = root["user"]?.jsonObject ?: return SignInResult.InvalidResponse
            val userId = cloudProfileDirectoryName(user.string("id") ?: return SignInResult.InvalidResponse)
            val email = user.string("email")?.takeIf { it.isNotBlank() } ?: return SignInResult.InvalidResponse
            val access = root.string("access_token")?.takeIf { it.isNotBlank() } ?: return SignInResult.InvalidResponse
            val refresh = root.string("refresh_token")?.takeIf { it.isNotBlank() } ?: return SignInResult.InvalidResponse
            val expires = (root["expires_in"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: return SignInResult.InvalidResponse
            SignInResult.Success(AuthSession(userId, email, access, refresh, expires))
        } catch (_: Exception) {
            SignInResult.InvalidResponse
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}

internal const val DELETE_ACCOUNT = "/functions/v1/delete-account"
internal const val WORKSPACE_RPC = "/rest/v1/rpc/ensure_personal_workspace"
data class PersonalWorkspace(val id: String, val timeZone: String)
