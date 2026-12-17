package app.assister.core.auth

import app.assister.core.platform.cloudProfileDirectoryName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Переходы выполняет внешняя по отношению к графу профиля оболочка. */
interface AccountProfileSwitcher {
    suspend fun openAccount(userId: String, workspace: PersonalWorkspace?)
    suspend fun openLocal()
    suspend fun hasUnsentChangesBeforeExit(): Boolean = false
    suspend fun matchesPendingIds(ids: Set<String>): Boolean = false
    suspend fun discardBeforeExit(ids: Set<String>, clearCredentials: suspend () -> Boolean): Boolean = false
    suspend fun deletionIds(): Set<String> = error("No active database")
    suspend fun removeDeletedAccount(id: String): Unit = error("No database cleanup")
    fun resumeAfterBlockedExit() = Unit
}

sealed interface AccountStatus {
    data object Deleted : AccountStatus
    data object Local : AccountStatus
    data class Recovery(val email: String, val changed: Boolean = false) : AccountStatus
    data class CheckEmail(val email: String) : AccountStatus
    data object SigningIn : AccountStatus
    data object SigningOut : AccountStatus
    data class SignedIn(val userId: String, val email: String, val error: AccountError? = null) : AccountStatus
    data class LocalError(val reason: AccountError) : AccountStatus
}

enum class AccountError { InvalidRecovery, ExpiredRecovery, RecoveryUnknown, RecoveryPasswordRejected, InvalidEmail, WeakPassword, RegistrationDisabled, DeliveryFailed, EmailUnconfirmed, DeleteExpired, DeleteChanged, DeleteUnknown, DeleteCleanup, InvalidCredentials, RateLimited, Network, InvalidResponse, ProfileUnavailable, RemoteSignOutUnavailable, GlobalRejected, GlobalUnconfirmed, GlobalCleanupFailed, SecureStorageUnavailable, SessionExpired, UnsentChanges, QueueUnavailable }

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
    private var expiresAt = 0L
    private var session: AuthSession? = null
        set(value) {
            field = value
            expiresAt = if (value == null) 0L else epochSeconds() + value.expiresInSeconds
        }

    internal suspend fun accessTokenFor(accountId: String): String? = lock.withLock {
        session?.takeIf { it.userId == accountId && mutableStatus.value is AccountStatus.SignedIn }?.accessToken
    }

    internal suspend fun recover(action: RecoveryAction) = lock.withLock {
        if (session != null) return@withLock
        if (store != null && recoverDeletion(store)) return@withLock
        mutableStatus.value = AccountStatus.SigningIn
        try {
            mutableStatus.value = auth.recover(action)
        } catch (e: CancellationException) {
            mutableStatus.value = AccountStatus.Local
            throw e
        }
    }

    internal suspend fun register(email: String, password: String) = lock.withLock {
        if (session != null) return@withLock
        if (store != null && recoverDeletion(store)) return@withLock
        mutableStatus.value = AccountStatus.SigningIn
        val result = try { auth.register(email, password) } catch (e: CancellationException) {
            mutableStatus.value = AccountStatus.Local
            throw e
        }
        mutableStatus.value = when (result) {
            RegistrationResult.CheckEmail -> AccountStatus.CheckEmail(email.trim())
            RegistrationResult.InvalidEmail -> AccountStatus.LocalError(AccountError.InvalidEmail)
            RegistrationResult.WeakPassword -> AccountStatus.LocalError(AccountError.WeakPassword)
            RegistrationResult.Disabled -> AccountStatus.LocalError(AccountError.RegistrationDisabled)
            RegistrationResult.RateLimited -> AccountStatus.LocalError(AccountError.RateLimited)
            RegistrationResult.DeliveryFailed -> AccountStatus.LocalError(AccountError.DeliveryFailed)
            RegistrationResult.Network -> AccountStatus.LocalError(AccountError.Network)
            RegistrationResult.InvalidResponse -> AccountStatus.LocalError(AccountError.InvalidResponse)
        }
    }

    internal val googleEnabled get() = auth.googleTest != null

    internal suspend fun googleLogin(): GoogleLogin = lock.withLock {
        val provider = auth.googleTest ?: return@withLock GoogleLogin.Failed
        if (session != null || (store != null && recoverDeletion(store))) return@withLock GoogleLogin.Failed
        mutableStatus.value = AccountStatus.SigningIn
        try {
            val response = provider.authorize() ?: return@withLock GoogleLogin.Cancelled
            if (response.status !in 200..299) return@withLock GoogleLogin.Failed
            val authenticated = auth.parseSession(response.body) as? SignInResult.Success ?: return@withLock GoogleLogin.Failed
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            openSession(authenticated.session)
            if (session != null) GoogleLogin.Ready else GoogleLogin.Failed
        } finally {
            if (mutableStatus.value == AccountStatus.SigningIn) mutableStatus.value = AccountStatus.Local
        }
    }

    internal suspend fun verifyEmailCode(email: String, code: String): CodeOutcome = lock.withLock {
        if (session != null || (store != null && recoverDeletion(store))) return@withLock CodeOutcome.Refused(EmailCodeError.InvalidResponse)
        mutableStatus.value = AccountStatus.SigningIn
        try {
            auth.verifyEmailCode(email, code, ::openSession)
        } finally {
            if (mutableStatus.value == AccountStatus.SigningIn) mutableStatus.value = AccountStatus.Local
        }
    }

    private suspend fun openSession(authenticated: AuthSession): Unit = withContext(NonCancellable) {
        if (store != null) {
            val saved = try {
                val now = epochSeconds()
                val duration = authenticated.expiresInSeconds
                now > 0 && duration <= Long.MAX_VALUE - now && store.write(
                    StoredSessionCodec.encode(StoredAuthSession(authenticated, now + duration))
                )
            } catch (_: Exception) { false }
            if (!saved) {
                mutableStatus.value = AccountStatus.LocalError(AccountError.SecureStorageUnavailable)
                auth.signOut(authenticated.accessToken)
                return@withContext
            }
        }
        try {
            profiles.openAccount(authenticated.userId, auth.personalWorkspace(authenticated))
            session = authenticated
            mutableStatus.value = AccountStatus.SignedIn(authenticated.userId, authenticated.email)
        } catch (_: Exception) {
            // Никакая неподтверждённая или закрытая сессия не публикуется в UI.
            session = null
            runCatching { profiles.openLocal() }
            mutableStatus.value = AccountStatus.LocalError(AccountError.ProfileUnavailable)
            // Удалённая сессия могла создаться, но профиль не открылся.
            runCatching { store?.clear() }
            auth.signOut(authenticated.accessToken)
        }
    }

    suspend fun signIn(email: String, password: String) = lock.withLock {
        if (session != null) return@withLock
        if (store != null && recoverDeletion(store)) return@withLock
        mutableStatus.value = AccountStatus.SigningIn
        val result = try { auth.signIn(email, password) } catch (e: CancellationException) {
            mutableStatus.value = AccountStatus.Local
            throw e
        }
        when (result) {
            is SignInResult.Success -> openSession(result.session)
            SignInResult.EmailUnconfirmed -> mutableStatus.value = AccountStatus.LocalError(AccountError.EmailUnconfirmed)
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
        if (recoverDeletion(storage)) return@withLock
        val result = try { StoredSessionRestorer(storage, auth, epochSeconds).restore() } catch (e: CancellationException) {
            mutableStatus.value = AccountStatus.Local
            throw e
        }
        when (result) {
            SessionRestoreResult.Missing -> mutableStatus.value = AccountStatus.Local
            SessionRestoreResult.Expired -> {
                runCatching { storage.clear() }
                mutableStatus.value = AccountStatus.LocalError(AccountError.SessionExpired)
            }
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

    /** Один наблюдатель на приложение. Смена профиля прерывает ожидание проверки. */
    suspend fun monitorSession() {
        if (store == null) return
        while (true) {
            val active = status.first { it is AccountStatus.SignedIn }
            val (current, deadline) = lock.withLock { session?.let { it to expiresAt } } ?: continue
            val margin = minOf(60L, current.expiresInSeconds / 2)
            var seconds = (deadline - epochSeconds() - margin).coerceIn(1, 3600)
            while (status.value === active) {
                if (withTimeoutOrNull(seconds * 1000) { status.first { it !== active } } != null) break
                if (recheck(current)) break
                seconds = 60
            }
        }
    }

    private suspend fun recheck(current: AuthSession): Boolean = lock.withLock {
        val storage = store ?: return@withLock true
        if (session !== current) return@withLock true
        withContext(NonCancellable) {
            when (val result = StoredSessionRestorer(storage, auth, epochSeconds).restore(current.userId)) {
                is SessionRestoreResult.Restored -> session = result.session
                SessionRestoreResult.Expired -> {
                    mutableStatus.value = AccountStatus.SigningOut
                    session = null
                    // Отзыв не даёт разрешения удалять правки на другом устройстве.
                    runCatching { profiles.hasUnsentChangesBeforeExit() }
                    runCatching { storage.clear() }
                    val opened = runCatching { profiles.openLocal() }.isSuccess
                    mutableStatus.value = AccountStatus.LocalError(
                        if (opened) AccountError.SessionExpired else AccountError.ProfileUnavailable
                    )
                }
                else -> return@withContext false
            }
            true
        }
    }

    private fun resume(current: AuthSession, error: AccountError) {
        profiles.resumeAfterBlockedExit()
        mutableStatus.value = AccountStatus.SignedIn(current.userId, current.email, error)
    }

    suspend fun deletionIds(): Set<String> = lock.withLock {
        check(session != null)
        profiles.deletionIds()
    }

    suspend fun deleteAccount(owner: String, password: String, ids: Set<String>) = lock.withLock {
        val current = session?.takeIf { it.userId == owner } ?: return@withLock
        val storage = store ?: return@withLock resume(current, AccountError.SecureStorageUnavailable)
        withContext(NonCancellable) {
            mutableStatus.value = AccountStatus.SigningOut
            val ticket = auth.deletion("prepare", token = current.accessToken)
            if (ticket == null || runCatching { cloudProfileDirectoryName(ticket) }.isFailure) {
                return@withContext resume(current, if (ticket == "invalid") AccountError.DeleteExpired else AccountError.Network)
            }
            val fresh = when (val result = auth.signIn(current.email, password)) {
                is SignInResult.Success -> result.session
                SignInResult.EmailUnconfirmed, SignInResult.InvalidCredentials -> return@withContext resume(current, AccountError.InvalidCredentials)
                SignInResult.RateLimited -> return@withContext resume(current, AccountError.RateLimited)
                else -> return@withContext resume(current, AccountError.Network)
            }
            try {
                if (fresh.userId != owner) return@withContext resume(current, AccountError.InvalidCredentials)
                val unchanged = try {
                    profiles.hasUnsentChangesBeforeExit()
                    profiles.deletionIds() == ids
                } catch (_: Exception) {
                    return@withContext resume(current, AccountError.QueueUnavailable)
                }
                if (!unchanged) return@withContext resume(current, AccountError.DeleteChanged)
                // Journal before commit. No password or second session is persisted.
                val original = StoredSessionCodec.encode(StoredAuthSession(current, expiresAt))
                if (!runCatching { storage.write("H11:$ticket:$original") }.getOrDefault(false)) {
                    return@withContext resume(current, AccountError.SecureStorageUnavailable)
                }
                val result = auth.deletion("commit", ticket, fresh.accessToken)
                when (if (result == "deleted" || result == "cancelled") result else auth.deletion("resolve", ticket)) {
                    "deleted" -> finishDeletion(storage, owner)
                    "cancelled" -> {
                        if (runCatching { storage.write(original) }.getOrDefault(false)) {
                            resume(current, AccountError.DeleteExpired)
                        } else hidePending(AccountError.SecureStorageUnavailable)
                    }
                    else -> hidePending(AccountError.DeleteUnknown)
                }
            } finally {
                if (mutableStatus.value != AccountStatus.Deleted) auth.signOut(fresh.accessToken)
            }
        }
    }

    private suspend fun hidePending(reason: AccountError) {
        session = null
        val hidden = runCatching { profiles.openLocal() }.isSuccess
        mutableStatus.value = AccountStatus.LocalError(if (hidden) reason else AccountError.ProfileUnavailable)
    }

    private suspend fun finishDeletion(storage: ProtectedSessionStore, id: String) {
        session = null
        mutableStatus.value = try {
            // Replace credentials with a local-only cleanup record before touching the files.
            // If this write fails the previous receipt can still be resolved after restart.
            runCatching { storage.write("H11-done:$id") }
            profiles.openLocal()
            profiles.removeDeletedAccount(id)
            check(storage.clear())
            AccountStatus.Deleted
        } catch (_: Exception) {
            AccountStatus.LocalError(AccountError.DeleteCleanup)
        }
    }

    /** Do not replace an unresolved receipt with another login. Resolve never submits a deletion. */
    private suspend fun recoverDeletion(storage: ProtectedSessionStore): Boolean {
        val saved = runCatching { storage.read() }.getOrNull()
        if (saved == ProtectedSessionRead.Missing) return false
        if (saved is ProtectedSessionRead.Found && saved.value.startsWith("H11-done:")) {
            val owner = runCatching { cloudProfileDirectoryName(saved.value.substringAfter(':')) }.getOrNull()
            if (owner == null) mutableStatus.value = AccountStatus.LocalError(AccountError.DeleteCleanup)
            else finishDeletion(storage, owner)
            return true
        }
        if (saved is ProtectedSessionRead.Found && !saved.value.startsWith("H11:")) return false
        if (saved !is ProtectedSessionRead.Found) {
            mutableStatus.value = AccountStatus.LocalError(AccountError.SecureStorageUnavailable)
            return true
        }
        val ticket = saved.value.substringAfter(':').substringBefore(':')
        val original = saved.value.substringAfter(":$ticket:")
        val stored = StoredSessionCodec.decode(original) as? SessionDecodeResult.Valid
        if (stored != null) {
            when (auth.deletion("resolve", ticket)) {
                "deleted" -> {
                    finishDeletion(storage, stored.value.session.userId)
                    return true
                }
                "cancelled" -> if (runCatching { storage.write(original) }.getOrDefault(false)) return false
            }
        }
        mutableStatus.value = AccountStatus.LocalError(AccountError.DeleteUnknown)
        return true
    }

    suspend fun signOut(confirmed: Set<String> = emptySet(), scope: SignOutScope = SignOutScope.Local) = lock.withLock {
        val current = session ?: return@withLock
        withContext(NonCancellable) {
            mutableStatus.value = AccountStatus.SigningOut
            var revoked = false
            val blocked = try {
                val pending = profiles.hasUnsentChangesBeforeExit()
                // Записи уже заблокированы. Не держим транзакцию Room во время запроса.
                if (scope == SignOutScope.Global) {
                    val failure = when {
                        confirmed.isEmpty() && pending -> AccountError.UnsentChanges
                        confirmed.isNotEmpty() && (!pending || !profiles.matchesPendingIds(confirmed)) -> AccountError.UnsentChanges
                        else -> when (auth.signOut(current.accessToken, scope)) {
                            RemoteSignOutResult.SignedOut -> null
                            RemoteSignOutResult.Rejected -> AccountError.GlobalRejected
                            RemoteSignOutResult.Unavailable -> AccountError.GlobalUnconfirmed
                        }
                    }
                    if (failure != null) {
                        resume(current, failure)
                        return@withContext
                    }
                    revoked = true
                }
                suspend fun clear() = store == null || runCatching { store.clear() }.getOrDefault(false)
                when {
                    confirmed.isNotEmpty() -> {
                        var storageFailed = false
                        val discarded = profiles.discardBeforeExit(confirmed) {
                            clear().also { storageFailed = !it }
                        }
                        when {
                            storageFailed -> AccountError.SecureStorageUnavailable
                            !discarded -> AccountError.UnsentChanges
                            else -> null
                        }
                    }
                    pending -> AccountError.UnsentChanges
                    !clear() -> AccountError.SecureStorageUnavailable
                    else -> null
                }
            } catch (_: Exception) {
                AccountError.QueueUnavailable
            }
            if (blocked != null && !revoked) {
                resume(current, blocked)
                return@withContext
            }
            try {
                profiles.openLocal()
            } catch (_: Exception) {
                // Доступ к старому графу и токену не публикуем как активный после ошибки перехода.
                session = null
                mutableStatus.value = AccountStatus.LocalError(AccountError.ProfileUnavailable)
                if (!revoked) auth.signOut(current.accessToken)
                return@withContext
            }
            session = null
            if (revoked && blocked != null) {
                runCatching { store?.clear() }
                mutableStatus.value = AccountStatus.LocalError(AccountError.GlobalCleanupFailed)
                return@withContext
            }
            mutableStatus.value = AccountStatus.Local
            if (!revoked && auth.signOut(current.accessToken) != RemoteSignOutResult.SignedOut) {
                mutableStatus.value = AccountStatus.LocalError(AccountError.RemoteSignOutUnavailable)
            }
        }
    }
}
