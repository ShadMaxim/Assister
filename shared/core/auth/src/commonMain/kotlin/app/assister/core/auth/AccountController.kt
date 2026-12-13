package app.assister.core.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Долгоживущий контроллер принадлежит оболочке приложения, а не отдельному профилю. */
interface AccountController {
    val status: StateFlow<AccountStatus>
    fun signIn(email: String, password: String)
    fun signOut()
}

/** Network clients can borrow the active account's token without exposing it through UI state. */
fun interface AccountSyncAccess {
    suspend fun tokenFor(accountId: String): String?
}

class ScopedAccountController(
    private val coordinator: AccountSessionCoordinator,
    private val applicationScope: CoroutineScope,
) : AccountController, AccountSyncAccess {
    override val status: StateFlow<AccountStatus> = coordinator.status
    override suspend fun tokenFor(accountId: String): String? = coordinator.accessTokenFor(accountId)
    private val signingIn = kotlinx.coroutines.flow.MutableStateFlow(false)
    override fun signIn(email: String, password: String) {
        if (!signingIn.compareAndSet(false, true)) return
        applicationScope.launch {
            try { coordinator.signIn(email, password) }
            finally { signingIn.value = false }
        }
    }
    override fun signOut() {
        applicationScope.launch { coordinator.signOut() }
    }
}

/** Без подключённого клиента доступен только локальный профиль. */
object LocalOnlyAccountController : AccountController {
    private val local = kotlinx.coroutines.flow.MutableStateFlow<AccountStatus>(AccountStatus.Local)
    override val status: StateFlow<AccountStatus> = local
    override fun signIn(email: String, password: String) = Unit
    override fun signOut() = Unit
}
