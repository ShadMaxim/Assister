package app.assister.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Скрытие подтверждается после удаления окна из Compose либо после завершения композиции. */
internal class DesktopProfileVisibility {
    private val lock = Any()
    private val mutableVisible = MutableStateFlow(true)
    val visible = mutableVisible.asStateFlow()
    private var compositionEnded = false
    private var pending: CompletableDeferred<Unit>? = null

    suspend fun hideAndAwait() {
        val acknowledgement = synchronized(lock) {
            if (compositionEnded) return
            pending ?: CompletableDeferred<Unit>().also {
                pending = it
                mutableVisible.value = false
            }
        }
        acknowledgement.await()
    }

    fun confirmHidden() = synchronized(lock) {
        if (!mutableVisible.value) pending?.complete(Unit)
    }

    fun compositionEnded() = synchronized(lock) {
        compositionEnded = true
        pending?.complete(Unit)
    }
}

@Composable
internal fun ProfileVisibilityGate(visibility: DesktopProfileVisibility, content: @Composable () -> Unit) {
    val visible by visibility.visible.collectAsState()
    if (visible) content() else SideEffect { visibility.confirmHidden() }
}
