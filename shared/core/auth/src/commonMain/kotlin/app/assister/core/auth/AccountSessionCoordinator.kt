package app.assister.core.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Переходы выполняет внешняя по отношению к графу профиля оболочка. */
interface AccountProfileSwitcher {
    suspend fun openAccount(userId: String, workspace: PersonalWorkspace?)
    suspend fun openLocal()
}

sealed interface AccountStatus {
    data object Local : AccountStatus
    data object SigningIn : AccountStatus
    data object SigningOut : AccountStatus
    data class SignedIn(val userId: String, val email: String, val error: AccountError? = null) : AccountStatus
    data class LocalError(val reason: AccountError) : AccountStatus
}

enum class AccountError { InvalidCredentials, RateLimited, Network, InvalidResponse, ProfileUnavailable, RemoteSignOutUnavailable, SecureStorageUnavailable, SessionExpired }

/**
 * Работает в области приложения, переживающей пересоздание графа профиля.
 * При наличии защищённого хранилища сохраняет сессию до открытия облачного профиля.
 */
class AccountSessionCoordinator(
    private val auth: SupabasePasswordAuth,
    private val profiles: AccountProfileSwitcher,
    private val store: ProtectedSessionStore? = null,
    private val epochSeconds: () -> Long = { 0L },
) {
    private val lock = Mutex()
    private val mutableStatus = MutableStateFlow<AccountStatus>(AccountStatus.Local)
    val status: StateFlow<AccountStatus> = mutableStatus.asStateFlow()
    private var session: AuthSession? = null

    internal suspend fun accessTokenFor(accountId: String): String? = lock.withLock {
        session?.takeIf { it.userId == accountId && mutableStatus.value is AccountStatus.SignedIn }?.accessToken
    }

    suspend fun signIn(email: String, password: String) = lock.withLock {
        if (session != null) return@withLock
        mutableStatus.value = AccountStatus.SigningIn
        val result = try { auth.signIn(email, password) } catch (e: CancellationException) {
            mutableStatus.value = AccountStatus.Local
            throw e
        }
        when (result) {
            is SignInResult.Success -> withContext(NonCancellable) {
                if (store != null) {
                    val saved = try {
                        val now = epochSeconds()
                        val duration = result.session.expiresInSeconds
                        now > 0 && duration <= Long.MAX_VALUE - now && store.write(
                            StoredSessionCodec.encode(StoredAuthSession(result.session, now + duration))
                        )
                    } catch (_: Exception) { false }
                    if (!saved) {
                        mutableStatus.value = AccountStatus.LocalError(AccountError.SecureStorageUnavailable)
                        auth.signOut(result.session.accessToken)
                        return@withContext
                    }
                }
                try {
                    profiles.openAccount(result.session.userId, auth.personalWorkspace(result.session))
                    session = result.session
                    mutableStatus.value = AccountStatus.SignedIn(result.session.userId, result.session.email)
                } catch (_: Exception) {
                    // Никакая неподтверждённая или закрытая сессия не публикуется в UI.
                    session = null
                    runCatching { profiles.openLocal() }
                    mutableStatus.value = AccountStatus.LocalError(AccountError.ProfileUnavailable)
                    // Удалённая сессия могла создаться, но профиль не открылся.
                    runCatching { store?.clear() }
                    auth.signOut(result.session.accessToken)
                }
            }
            SignInResult.InvalidCredentials -> mutableStatus.value = AccountStatus.LocalError(AccountError.InvalidCredentials)
            SignInResult.RateLimited -> mutableStatus.value = AccountStatus.LocalError(AccountError.RateLimited)
            SignInResult.Unavailable -> mutableStatus.value = AccountStatus.LocalError(AccountError.Network)
            SignInResult.InvalidResponse -> mutableStatus.value = AccountStatus.LocalError(AccountError.InvalidResponse)
        }
    }

    /** Проверяет сохранённый токен и открывает профиль только после его безопасной замены. */
    suspend fun restore() = lock.withLock {
        val storage = store ?: return@withLock
        if (session != null) return@withLock
        mutableStatus.value = AccountStatus.SigningIn
        val result = try { StoredSessionRestorer(storage, auth, epochSeconds).restore() } catch (e: CancellationException) {
            mutableStatus.value = AccountStatus.Local
            throw e
        }
        when (result) {
            SessionRestoreResult.Missing -> mutableStatus.value = AccountStatus.Local
            SessionRestoreResult.Expired -> mutableStatus.value = AccountStatus.LocalError(AccountError.SessionExpired)
            SessionRestoreResult.NetworkUnavailable -> mutableStatus.value = AccountStatus.LocalError(AccountError.Network)
            SessionRestoreResult.RateLimited -> mutableStatus.value = AccountStatus.LocalError(AccountError.RateLimited)
            SessionRestoreResult.StorageUnavailable, SessionRestoreResult.Corrupt, SessionRestoreResult.UnsupportedVersion ->
                mutableStatus.value = AccountStatus.LocalError(AccountError.SecureStorageUnavailable)
            SessionRestoreResult.InvalidResponse -> mutableStatus.value = AccountStatus.LocalError(AccountError.InvalidResponse)
            is SessionRestoreResult.Restored -> withContext(NonCancellable) {
                try {
                    profiles.openAccount(result.session.userId, auth.personalWorkspace(result.session))
                    session = result.session
                    mutableStatus.value = AccountStatus.SignedIn(result.session.userId, result.session.email)
                } catch (_: Exception) {
                    runCatching { profiles.openLocal() }
                    mutableStatus.value = AccountStatus.LocalError(AccountError.ProfileUnavailable)
                }
            }
        }
    }

    /** Локальный профиль открывается до попытки сетевого выхода; сами базы не удаляются. */
    suspend fun signOut() = lock.withLock {
        val current = session ?: return@withLock
        withContext(NonCancellable) {
            mutableStatus.value = AccountStatus.SigningOut
            if (store != null && !runCatching { store.clear() }.getOrDefault(false)) {
                mutableStatus.value = AccountStatus.SignedIn(current.userId, current.email, AccountError.SecureStorageUnavailable)
                return@withContext
            }
            try {
                profiles.openLocal()
            } catch (_: Exception) {
                // Доступ к старому графу и токену не публикуем как активный после ошибки перехода.
                session = null
                mutableStatus.value = AccountStatus.LocalError(AccountError.ProfileUnavailable)
                return@withContext
            }
            session = null
            mutableStatus.value = AccountStatus.Local
            if (auth.signOut(current.accessToken) != RemoteSignOutResult.SignedOut) {
                mutableStatus.value = AccountStatus.LocalError(AccountError.RemoteSignOutUnavailable)
            }
        }
    }
}
