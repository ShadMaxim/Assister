package app.assister.core.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Only isolated test entry points implement this opt-in. */
interface EmailCodeTestTransport : AuthTransport

interface VerifiableEmailCodeTestTransport : EmailCodeTestTransport

enum class EmailCodeError { InvalidEmail, Network, RateLimited, Delivery, Incorrect, InvalidResponse }

data class EmailCodeState(
    val email: String = "",
    val sending: Boolean = false,
    val verifying: Boolean = false,
    val canVerify: Boolean = false,
    val sent: Boolean = false,
    val expired: Boolean = false,
    val retrySeconds: Int = 0,
    val error: EmailCodeError? = null,
) {
    companion object {
        const val DIGITS = 6
        const val VALID_SECONDS = 3600
        const val RESEND_SECONDS = 60
    }
}

internal suspend fun AuthTransport.requestEmailCode(email: String): EmailCodeState {
    val address = email.trim()
    if (!validRegistrationEmail(address)) return EmailCodeState(address, error = EmailCodeError.InvalidEmail)
    val payload = buildJsonObject { put("email", address); put("create_user", false) }
    val response = try {
        post("/auth/v1/otp", payload.toString())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return EmailCodeState(address, error = EmailCodeError.Network)
    }
    val retry = maxOf(EmailCodeState.RESEND_SECONDS, response.retryAfterSeconds ?: 0)
    return when (response.status) {
        in 200..299 -> EmailCodeState(address, sent = true, retrySeconds = retry)
        429 -> EmailCodeState(address, retrySeconds = retry, error = EmailCodeError.RateLimited)
        else -> EmailCodeState(address, error = EmailCodeError.Delivery)
    }
}

/** Per-address cooldown survives closing the form and switching between welcome and settings. */
internal class EmailCodeRequests(
    private val transport: AuthTransport,
    private val scope: CoroutineScope,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    private val initial = EmailCodeState(canVerify = transport is VerifiableEmailCodeTestTransport)
    private val mutable = MutableStateFlow(initial)
    val state = mutable.asStateFlow()
    private val gate = Mutex()
    private val attempts = mutableMapOf<String, Attempt>()
    private var timer: Job? = null
    private var active: Attempt? = null

    private class Attempt(val result: EmailCodeState, val at: TimeMark) {
        var rejectedAsExpired = false
        fun current(): EmailCodeState {
            val age = at.elapsedNow().inWholeSeconds.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            return result.copy(
                retrySeconds = (result.retrySeconds - age).coerceAtLeast(0),
                expired = rejectedAsExpired || (result.sent && age >= EmailCodeState.VALID_SECONDS),
            )
        }
    }

    suspend fun request(email: String) {
        if (!gate.tryLock()) return
        try {
            timer?.cancelAndJoin()
            val address = email.trim()
            val key = address.lowercase()
            attempts.entries.removeAll { it.value.current().retrySeconds == 0 }
            val attempt = attempts[key] ?: run {
                mutable.value = initial.copy(email = address, sending = true)
                val response = transport.requestEmailCode(address).copy(canVerify = initial.canVerify)
                Attempt(response, time.markNow()).also {
                    if (response.retrySeconds > 0) attempts[key] = it
                }
            }
            active = attempt
            mutable.value = attempt.current()
            timer = scope.launch {
                while (true) {
                    val current = attempt.current()
                    mutable.update { it.copy(retrySeconds = current.retrySeconds, expired = it.expired || current.expired) }
                    if (current.retrySeconds == 0 && (!current.sent || current.expired)) break
                    delay(if (current.retrySeconds > 0) 1000L else 30_000L)
                }
            }
        } catch (e: CancellationException) {
            active = null
            mutable.value = initial
            throw e
        } finally {
            gate.unlock()
        }
    }

    suspend fun verify(email: String, code: String, coordinator: AccountSessionCoordinator) {
        if (!initial.canVerify || !gate.tryLock()) return
        try {
            val current = active?.current() ?: return
            if (!current.sent || !current.email.equals(email.trim(), true) || mutable.value.expired) return
            if (current.expired) {
                mutable.update { it.copy(expired = true) }
                return
            }
            if (code.length != EmailCodeState.DIGITS || code.any { it !in '0'..'9' }) return
            mutable.update { it.copy(verifying = true, error = null) }
            when (val outcome = coordinator.verifyEmailCode(current.email, code)) {
                CodeOutcome.Accepted -> {
                    timer?.cancelAndJoin()
                    active = null
                    attempts.clear()
                    mutable.value = initial
                }
                CodeOutcome.Expired -> {
                    active?.rejectedAsExpired = true
                    mutable.update { it.copy(expired = true) }
                }
                is CodeOutcome.Refused -> mutable.update { it.copy(error = outcome.reason) }
            }
        } finally {
            mutable.update { it.copy(verifying = false) }
            gate.unlock()
        }
    }
}

internal sealed interface CodeOutcome {
    data object Accepted : CodeOutcome
    data object Expired : CodeOutcome
    class Refused(val reason: EmailCodeError) : CodeOutcome
}
