package app.assister.core.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.async

enum class DiscardResult { QueueChanged, Blocked, SignedOut }

/** Долгоживущий контроллер принадлежит оболочке приложения, а не отдельному профилю. */
interface AccountController {
    val status: StateFlow<AccountStatus>
    fun signIn(email: String, password: String)
    fun signOut(scope: SignOutScope = SignOutScope.Local)
    val supportsDiscard: Boolean get() = false
    suspend fun discardAndSignOut(ids: Set<String>, scope: SignOutScope = SignOutScope.Local): DiscardResult = DiscardResult.Blocked
}

/** Network clients can borrow the active account's token without exposing it through UI state. */
fun interface AccountSyncAccess {
    suspend fun tokenFor(accountId: String): String?
}

class ScopedAccountController(
    private val coordinator: AccountSessionCoordinator,
    private val applicationScope: CoroutineScope,
    override val supportsDiscard: Boolean = false,
) : AccountController, AccountSyncAccess {
    override val status: StateFlow<AccountStatus> = coordinator.status
    override suspend fun tokenFor(accountId: String): String? = coordinator.accessTokenFor(accountId)
    private val signingIn = kotlinx.coroutines.flow.MutableStateFlow(false)
    private val signingOut = kotlinx.coroutines.flow.MutableStateFlow(false)
    override fun signIn(email: String, password: String) {
        if (!signingIn.compareAndSet(false, true)) return
        applicationScope.launch {
            try { coordinator.signIn(email, password) }
            finally { signingIn.value = false }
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
        if (!supportsDiscard || ids.isEmpty() || status.value !is AccountStatus.SignedIn) return DiscardResult.Blocked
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
