package app.assister.desktop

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

/** Граф и область задач одного профиля; недействительны после следующего переключения. */
internal class DesktopProfileGraphSession(
    val graph: DesktopAppGraph,
    val profile: DatabaseProfile,
    val scope: CoroutineScope,
    internal val job: kotlinx.coroutines.Job,
) {
    val startupFinished = kotlinx.coroutines.CompletableDeferred<Unit>()
}

/** Вызывающая оболочка скрывает и удаляет старый UI до возврата из hideUi. */
internal class DesktopProfileGraphs(
    private val factory: DesktopAppGraph.Factory,
    private val accountController: AccountController = LocalOnlyAccountController,
    private val hideUi: suspend () -> Unit,
) {
    private val mutex = Mutex()
    private val owner = SessionOwner()
    private var current: DesktopProfileGraphSession? = null

    suspend fun switchTo(profile: DatabaseProfile): DesktopProfileGraphSession {
        if (profile is DatabaseProfile.Cloud) cloudProfileDirectoryName(profile.accountId)
        checkOutsideSession()
        return mutex.withLock {
            checkOutsideSession()
            disposeCurrent()
            val graph = factory.create(profile, accountController)
            // Создаём базу до публикации сессии, чтобы её можно было гарантированно закрыть.
            graph.database
            val job = SupervisorJob()
            DesktopProfileGraphSession(graph, profile, CoroutineScope(graph.dispatchers.io + job + owner), job)
                .also { current = it }
        }
    }

    suspend fun close() {
        checkOutsideSession()
        mutex.withLock { checkOutsideSession(); disposeCurrent() }
    }

    private suspend fun disposeCurrent() {
        val old = current ?: return
        hideUi()
        withContext(NonCancellable) {
            try {
                old.job.cancelAndJoin()
                old.graph.dispatchers.profileJob?.cancelAndJoin()
            } finally {
                old.graph.database.close()
                current = null
            }
        }
    }

    internal suspend fun checkOutsideSession() {
        check(currentCoroutineContext()[SessionOwner] !== owner) {
            "Switching must run outside the profile scope"
        }
    }

    private class SessionOwner : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<SessionOwner>
    }
}
