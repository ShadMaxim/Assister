package app.assister.core.auth

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SessionRestoreResult {
    data object Missing : SessionRestoreResult
    class Restored(val session: AuthSession) : SessionRestoreResult {
        override fun toString(): String = "Restored([REDACTED])"
    }
    data object Expired : SessionRestoreResult
    data object NetworkUnavailable : SessionRestoreResult
    data object RateLimited : SessionRestoreResult
    data object StorageUnavailable : SessionRestoreResult
    data object Corrupt : SessionRestoreResult
    data object UnsupportedVersion : SessionRestoreResult
    data object InvalidResponse : SessionRestoreResult
}

/**
 * Подготавливает сессию к открытию профиля при запуске приложения.
 * Токен проверяется сервером, а обновлённая пара сначала записывается в хранилище.
 */
class StoredSessionRestorer(
    private val store: ProtectedSessionStore,
    private val auth: SupabasePasswordAuth,
    private val epochSeconds: () -> Long,
) {
    private val lock = Mutex()

    suspend fun restore(): SessionRestoreResult = lock.withLock {
        val encoded = when (val read = store.read()) {
            ProtectedSessionRead.Missing -> return@withLock SessionRestoreResult.Missing
            ProtectedSessionRead.Unavailable -> return@withLock SessionRestoreResult.StorageUnavailable
            is ProtectedSessionRead.Found -> read.value
        }
        val old = when (val decoded = StoredSessionCodec.decode(encoded)) {
            SessionDecodeResult.Corrupt -> return@withLock SessionRestoreResult.Corrupt
            SessionDecodeResult.UnsupportedVersion -> return@withLock SessionRestoreResult.UnsupportedVersion
            is SessionDecodeResult.Valid -> decoded.value.session
        }
        // Refresh вращает токен на сервере: после начала запроса завершаем и сохранение,
        // даже если экран или корутина запуска приложения уже закрываются.
        withContext(NonCancellable) {
            when (val refreshed = auth.refresh(old.refreshToken, old.userId)) {
                RefreshResult.SessionExpired -> SessionRestoreResult.Expired
                RefreshResult.RateLimited -> SessionRestoreResult.RateLimited
                RefreshResult.Unavailable -> SessionRestoreResult.NetworkUnavailable
                RefreshResult.InvalidResponse -> SessionRestoreResult.InvalidResponse
                is RefreshResult.Success -> {
                    val now = epochSeconds()
                    val lifetime = refreshed.session.expiresInSeconds
                    if (now <= 0 || lifetime > Long.MAX_VALUE - now) return@withContext SessionRestoreResult.InvalidResponse
                    val serialized = try {
                        StoredSessionCodec.encode(StoredAuthSession(refreshed.session, now + lifetime))
                    } catch (_: IllegalArgumentException) {
                        return@withContext SessionRestoreResult.InvalidResponse
                    }
                    if (store.write(serialized)) SessionRestoreResult.Restored(refreshed.session)
                    else SessionRestoreResult.StorageUnavailable
                }
            }
        }
    }
}
