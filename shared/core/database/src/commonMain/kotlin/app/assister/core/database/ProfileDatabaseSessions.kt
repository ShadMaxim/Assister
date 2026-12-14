package app.assister.core.database

import app.assister.core.platform.AppDirectories
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Состояние хранения, а не сигнал готовности интерфейса. StateFlow может объединять
 * быстрые переходы: скрытие и удаление старого UI должны подтверждаться отдельно.
 */
sealed interface ProfileDatabaseState {
    data object Hidden : ProfileDatabaseState
    data class Active(val session: ProfileDatabaseSession) : ProfileDatabaseState
}

sealed interface DatabaseProfile {
    data object Local : DatabaseProfile
    data class Cloud(val accountId: String, val workspaceId: String? = null, val initialTimeZone: String? = null) : DatabaseProfile {
        // Принадлежит экземпляру графа, не сохраняется в базе.
        val signingOut = MutableStateFlow(false)
    }
}

/** Доступен только до следующего переключения; наблюдения запускаются в [scope]. */
class ProfileDatabaseSession internal constructor(
    val database: AssisterDatabase,
    val scope: CoroutineScope,
    internal val job: kotlinx.coroutines.Job,
)

/**
 * Управляет одной открытой базой. Клиент обязан запускать наблюдения в scope сессии
 * и уничтожать интерфейс старого профиля при переключении. Переключать профиль нужно
 * из внешнего scope, а не из scope закрываемой сессии. hideActiveUi обязан дождаться
 * удаления интерфейса старого профиля. К приложению ещё не подключён.
 */
class ProfileDatabaseSessions(
    private val directories: AppDirectories,
    private val context: CoroutineContext,
    private val hideActiveUi: suspend () -> Unit,
) {
    private val mutex = Mutex()
    private val owner = SessionOwner()
    private var current: ProfileDatabaseSession? = null
    private val mutableState = MutableStateFlow<ProfileDatabaseState>(ProfileDatabaseState.Hidden)
    val state = mutableState.asStateFlow()

    suspend fun switchTo(profile: DatabaseProfile): ProfileDatabaseSession {
        // Невалидный идентификатор не должен закрыть текущую базу.
        val file = when (profile) {
            DatabaseProfile.Local -> directories.databaseFile
            is DatabaseProfile.Cloud -> directories.cloudDatabaseFile(profile.accountId)
        }
        checkOutsideSession()
        return mutex.withLock {
            checkOutsideSession()
            mutableState.value = ProfileDatabaseState.Hidden
            if (current != null) hideActiveUi()
            closeCurrent()
            val database = buildAssisterDatabase(file, context)
            val job = SupervisorJob()
            ProfileDatabaseSession(database, CoroutineScope(context + job + owner), job).also {
                current = it
                mutableState.value = ProfileDatabaseState.Active(it)
            }
        }
    }

    suspend fun close() {
        checkOutsideSession()
        mutex.withLock {
            checkOutsideSession()
            mutableState.value = ProfileDatabaseState.Hidden
            if (current != null) hideActiveUi()
            closeCurrent()
        }
    }

    private suspend fun checkOutsideSession() {
        check(currentCoroutineContext()[SessionOwner] !== owner) {
            "Profile switching must run outside the active profile scope"
        }
    }

    private class SessionOwner : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<SessionOwner>
    }

    private suspend fun closeCurrent() = withContext(NonCancellable) {
        val session = current ?: return@withContext
        try {
            session.job.cancelAndJoin()
        } finally {
            session.database.close()
            current = null
        }
    }
}
