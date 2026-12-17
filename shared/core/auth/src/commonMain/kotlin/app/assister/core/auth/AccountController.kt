package app.assister.core.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.async

enum class DiscardResult { QueueChanged, Blocked, SignedOut }

/** Долгоживущий контроллер принадлежит оболочке приложения, а не отдельному профилю. */
interface AccountController {
    val google: StateFlow<GoogleLogin>? get() = null
    fun googleLogin(cancel: Boolean) = Unit
    val emailCode: StateFlow<EmailCodeState>? get() = null
    fun verifyEmailCode(email: String, code: String) = Unit
    fun requestEmailCode(email: String) = Unit
    val status: StateFlow<AccountStatus>
    fun recover(action: RecoveryAction) = Unit
    fun register(email: String, password: String) = Unit
    fun signIn(email: String, password: String)
    suspend fun deletionIds(): Set<String> = error("No active profile")
    fun deleteAccount(password: String, ids: Set<String>) = Unit
    fun signOut(scope: SignOutScope = SignOutScope.Local)
    val discardScopes: Set<SignOutScope> get() = emptySet()
    suspend fun discardAndSignOut(ids: Set<String>, scope: SignOutScope = SignOutScope.Local): DiscardResult = DiscardResult.Blocked
}

/** Network clients can borrow the active account's token without exposing it through UI state. */
fun interface AccountSyncAccess {
    suspend fun tokenFor(accountId: String): String?
}

class ScopedAccountController(
    private val coordinator: AccountSessionCoordinator,
    private val applicationScope: CoroutineScope,
    override val discardScopes: Set<SignOutScope> = emptySet(),
    codeTransport: EmailCodeTestTransport? = null,
) : AccountController, AccountSyncAccess {
    private val login = if (coordinator.googleEnabled) kotlinx.coroutines.flow.MutableStateFlow(GoogleLogin.Ready) else null
    override val google: StateFlow<GoogleLogin>? = login
    private val pending = kotlinx.coroutines.flow.MutableStateFlow<kotlinx.coroutines.Job?>(null)
    override fun googleLogin(cancel: Boolean) {
        val state = login ?: return
        if (cancel) {
            pending.value?.cancel()
            return
        }
        submit {
            pending.value = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
            state.value = GoogleLogin.Waiting
            try {
                state.value = coordinator.googleLogin()
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                state.value = GoogleLogin.TimedOut
            } catch (e: kotlinx.coroutines.CancellationException) {
                state.value = GoogleLogin.Cancelled
                throw e
            } catch (_: Exception) {
                state.value = GoogleLogin.Failed
            } finally {
                pending.value = null
            }
        }
    }

    private val codes = codeTransport?.let { EmailCodeRequests(it, applicationScope) }
    override val emailCode = codes?.state
    override fun verifyEmailCode(email: String, code: String) {
        val requests = codes ?: return
        submit { requests.verify(email, code, coordinator) }
    }
    override fun requestEmailCode(email: String) {
        val requests = codes ?: return
        if (status.value is AccountStatus.SignedIn) return
        submit { requests.request(email) }
    }
    override val status: StateFlow<AccountStatus> = coordinator.status
    override suspend fun tokenFor(accountId: String): String? = coordinator.accessTokenFor(accountId)
    private val signingIn = kotlinx.coroutines.flow.MutableStateFlow(false)
    private val signingOut = kotlinx.coroutines.flow.MutableStateFlow(false)
    override fun recover(action: RecoveryAction) = submit { coordinator.recover(action) }
    override fun register(email: String, password: String) = submit { coordinator.register(email, password) }
    override fun signIn(email: String, password: String) = submit { coordinator.signIn(email, password) }

    private fun submit(action: suspend () -> Unit) {
        if (!signingIn.compareAndSet(false, true)) return
        applicationScope.launch {
            try { action() }
            finally { signingIn.value = false }
        }
    }
    override suspend fun deletionIds() = coordinator.deletionIds()

    override fun deleteAccount(password: String, ids: Set<String>) {
        val current = status.value as? AccountStatus.SignedIn ?: return
        if (!signingOut.compareAndSet(false, true)) return
        applicationScope.launch {
            try { coordinator.deleteAccount(current.userId, password, ids) }
            finally { signingOut.value = false }
        }
    }

    override fun signOut(scope: SignOutScope) {
        if (status.value !is AccountStatus.SignedIn || !signingOut.compareAndSet(false, true)) return
        applicationScope.launch {
            try { coordinator.signOut(scope = scope) }
            finally { signingOut.value = false }
        }
    }

    override suspend fun discardAndSignOut(ids: Set<String>, scope: SignOutScope): DiscardResult {
        if (scope !in discardScopes || ids.isEmpty() || status.value !is AccountStatus.SignedIn) return DiscardResult.Blocked
        if (!signingOut.compareAndSet(false, true)) return DiscardResult.Blocked
        val confirmed = ids.toSet()
        // The profile scope is cancelled by a successful switch. Finish the exit in the shell.
        return applicationScope.async {
            try {
                coordinator.signOut(confirmed, scope)
                val active = status.value as? AccountStatus.SignedIn
                when {
                    active == null -> DiscardResult.SignedOut
                    active.error == AccountError.UnsentChanges -> DiscardResult.QueueChanged
                    else -> DiscardResult.Blocked
                }
            } finally { signingOut.value = false }
        }.await()
    }
}

/** Без подключённого клиента доступен только локальный профиль. */
object LocalOnlyAccountController : AccountController {
    private val local = kotlinx.coroutines.flow.MutableStateFlow<AccountStatus>(AccountStatus.Local)
    override val status: StateFlow<AccountStatus> = local
    override fun signIn(email: String, password: String) = Unit
    override fun signOut(scope: SignOutScope) = Unit
}
