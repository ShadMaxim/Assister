package app.assister.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import app.assister.core.database.DatabaseProfile
import app.assister.core.auth.AccountController
import app.assister.core.auth.LocalOnlyAccountController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Управляет сменой графа; оболочка должна вывести [DesktopProfileHostContent]. */
internal class DesktopProfileHost(factory: DesktopAppGraph.Factory, accountController: AccountController = LocalOnlyAccountController) {
    private val transition = Mutex()
    private val lock = Any()
    private val mutableSession = MutableStateFlow<DesktopProfileGraphSession?>(null)
    val session = mutableSession.asStateFlow()
    private var acknowledgement: CompletableDeferred<Unit>? = null
    private var compositionEnded = false
    private var hiddenConfirmed = false
    private val graphs = DesktopProfileGraphs(factory, accountController) { hideAndAwait() }

    suspend fun switchTo(profile: DatabaseProfile): DesktopProfileGraphSession {
        graphs.checkOutsideSession()
        return transition.withLock {
            // Когда скрытие уже началось, отмена экрана входа или выхода не должна
            // оставить старый граф открытым без отображаемой сессии.
            withContext(NonCancellable) {
                graphs.switchTo(profile).also {
                    synchronized(lock) {
                        hiddenConfirmed = false
                        mutableSession.value = it
                    }
                }
            }
        }
    }

    suspend fun close() {
        graphs.checkOutsideSession()
        transition.withLock { withContext(NonCancellable) { graphs.close() } }
    }

    private suspend fun hideAndAwait() {
        val pending = synchronized(lock) {
            if (compositionEnded || (mutableSession.value == null && hiddenConfirmed)) return
            acknowledgement ?: CompletableDeferred<Unit>().also {
                acknowledgement = it
                mutableSession.value = null
            }
        }
        pending.await()
        synchronized(lock) { if (acknowledgement === pending) acknowledgement = null }
    }

    fun confirmHidden() = synchronized(lock) {
        if (mutableSession.value == null) {
            hiddenConfirmed = true
            acknowledgement?.complete(Unit)
        }
    }

    fun compositionEnded() = synchronized(lock) {
        compositionEnded = true
        acknowledgement?.complete(Unit)
    }
}

@Composable
internal fun DesktopProfileHostContent(host: DesktopProfileHost, content: @Composable (DesktopProfileGraphSession) -> Unit) {
    val session by host.session.collectAsState()
    val active = session
    if (active == null) SideEffect { host.confirmHidden() }
    else key(active) { content(active) }
}
