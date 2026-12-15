package app.assister.android

import android.content.Context
import app.assister.data.board.OperationTransport
import app.assister.core.database.DatabaseProfile
import app.assister.core.auth.AccountController
import app.assister.core.auth.LocalOnlyAccountController
import app.assister.core.platform.cloudProfileDirectoryName
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Граф и задачи Android-профиля. Действительны до завершения сессии. */
internal class AndroidProfileGraphSession(
    val graph: AndroidAppGraph,
    val profile: DatabaseProfile,
    val scope: CoroutineScope,
    internal val job: kotlinx.coroutines.Job,
)

/**
 * Вызывающий код обязан дождаться удаления интерфейса в hideUi до закрытия базы.
 * Вызов переключения выполняется вне области закрываемой сессии.
 */
internal class AndroidProfileGraphs(
    private val context: Context,
    private val factory: AndroidAppGraph.Factory,
    private val transport: OperationTransport,
    private val accountController: AccountController = LocalOnlyAccountController,
) {
    private val mutex = Mutex()
    private val owner = SessionOwner()
    private var current: AndroidProfileGraphSession? = null

    suspend fun switchTo(
        profile: DatabaseProfile,
        afterStopped: suspend () -> Unit = {},
        hideUi: suspend () -> Unit,
    ): AndroidProfileGraphSession {
        if (profile is DatabaseProfile.Cloud) cloudProfileDirectoryName(profile.accountId)
        checkOutsideSession()
        return mutex.withLock {
            checkOutsideSession()
            disposeCurrent(hideUi, afterStopped)
            val graph = factory.create(context, profile, accountController, transport)
            graph.database
            val job = SupervisorJob()
            AndroidProfileGraphSession(graph, profile, CoroutineScope(graph.dispatchers.io + job + owner), job)
                .also { current = it }
        }
    }

    suspend fun close(hideUi: suspend () -> Unit) {
        checkOutsideSession()
        mutex.withLock { checkOutsideSession(); disposeCurrent(hideUi) {} }
    }

    private suspend fun disposeCurrent(hideUi: suspend () -> Unit, afterStopped: suspend () -> Unit) {
        val old = current
        if (old == null) {
            // После неудачной очистки повторяем её прежде, чем открыть другой профиль.
            afterStopped()
            return
        }
        hideUi()
        withContext(NonCancellable) {
            try {
                old.job.cancelAndJoin()
                old.graph.dispatchers.profileJob?.cancelAndJoin()
                afterStopped()
            } finally { old.graph.database.close(); current = null }
        }
    }

    internal suspend fun checkOutsideSession() {
        check(currentCoroutineContext()[SessionOwner] !== owner) { "Switching must run outside the profile scope" }
    }

    private class SessionOwner : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<SessionOwner>
    }
}
