package app.assister.core.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

sealed class RecoveryAction(val email: String) {
    class Request(email: String) : RecoveryAction(email)
    class Reset(email: String, val link: String, val password: String) : RecoveryAction(email)
    final override fun toString() = "RecoveryAction([REDACTED])"
}

internal fun recoveryToken(link: String): String? {
    val prefix = AssisterAuthConfig.PROJECT_URL + "/auth/v1/verify?"
    val value = link.trim()
    if (value.length > 4096 || !value.startsWith(prefix) || '#' in value || value.any { it.isWhitespace() }) return null
    val fields = value.removePrefix(prefix).split('&').groupBy { it.substringBefore('=') }
    if (fields.keys.any { it !in setOf("token", "type", "redirect_to") }) return null
    if (fields["type"]?.singleOrNull() != "type=recovery") return null
    val token = fields["token"]?.singleOrNull()?.substringAfter('=', "") ?: return null
    return token.takeIf { it.matches(Regex("[A-Za-z0-9_-]{32,256}")) }
}

internal class PasswordRecovery(
    private val transport: AuthTransport,
    private val auth: SupabasePasswordAuth,
) {
    suspend fun execute(action: RecoveryAction): AccountStatus {
        val email = action.email.trim()
        if (!validRegistrationEmail(email)) return AccountStatus.LocalError(AccountError.InvalidEmail)
        return try {
            when (action) {
                is RecoveryAction.Request -> request(email)
                is RecoveryAction.Reset -> reset(email, action)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AccountStatus.LocalError(AccountError.Network)
        }
    }

    private suspend fun request(email: String): AccountStatus {
        val response = transport.post("/auth/v1/recover", buildJsonObject { put("email", email) }.toString())
        return when {
            response.status in 200..299 || auth.errorCode(response) == "user_not_found" -> AccountStatus.Recovery(email)
            response.status == 429 -> AccountStatus.LocalError(AccountError.RateLimited)
            else -> AccountStatus.LocalError(AccountError.DeliveryFailed)
        }
    }

    private suspend fun reset(email: String, action: RecoveryAction.Reset): AccountStatus {
        if (action.password.length < 8) return AccountStatus.LocalError(AccountError.WeakPassword)
        val token = recoveryToken(action.link) ?: return AccountStatus.LocalError(AccountError.InvalidRecovery)
        val proof = buildJsonObject { put("type", "recovery"); put("token_hash", token) }
        val verified = transport.post("/auth/v1/verify", proof.toString())
        if (verified.status == 429) return AccountStatus.LocalError(AccountError.RateLimited)
        if (verified.status >= 500) return AccountStatus.LocalError(AccountError.Network)
        if (verified.status !in 200..299) return AccountStatus.LocalError(AccountError.ExpiredRecovery)
        val session = (auth.parseSession(verified.body) as? SignInResult.Success)?.session
            ?: return AccountStatus.LocalError(AccountError.InvalidResponse)
        try {
            if (!session.email.equals(email, true)) return AccountStatus.LocalError(AccountError.InvalidRecovery)
            val payload = buildJsonObject { put("password", action.password) }
            val response = try {
                transport.updatePassword(payload.toString(), session.accessToken)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return AccountStatus.LocalError(AccountError.RecoveryUnknown)
            }
            if (response.status in 200..299) {
                val user = runCatching { Json.parseToJsonElement(response.body).jsonObject }.getOrNull()
                if ((user?.get("id") as? JsonPrimitive)?.contentOrNull == session.userId) {
                    return AccountStatus.Recovery(email, changed = true)
                }
                return AccountStatus.LocalError(AccountError.RecoveryUnknown)
            }
            val error = when (auth.errorCode(response)) {
                "weak_password", "same_password" -> AccountError.RecoveryPasswordRejected
                else -> if (response.status >= 500) AccountError.RecoveryUnknown else AccountError.ExpiredRecovery
            }
            return AccountStatus.LocalError(error)
        } finally {
            // Never install the recovery session in the profile or its secure store.
            withContext(NonCancellable) { auth.signOut(session.accessToken) }
        }
    }
}
