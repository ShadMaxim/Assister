package app.assister.core.files.impl

import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import app.assister.core.files.FilePicker
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

/** Выбор места через Storage Access Framework; экземпляр принадлежит графу профиля. */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidFilePicker : FilePicker {
    private val lock = Any()
    private var launcher: ActivityResultLauncher<String>? = null
    private var continuation: CancellableContinuation<String?>? = null

    fun register(activity: ComponentActivity) {
        val registered = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val pending = synchronized(lock) { continuation.also { continuation = null } }
            pending?.resume(uri?.toString())
        }
        synchronized(lock) { launcher = registered }
    }

    /** Вызывается на главном потоке до уничтожения Activity при смене профиля. */
    fun cancelForProfileChange() {
        val pending = synchronized(lock) {
            launcher = null
            continuation.also { continuation = null }
        }
        pending?.cancel()
    }

    override suspend fun pickSaveLocation(suggestedName: String): String? = suspendCancellableCoroutine { pending ->
        val currentLauncher = synchronized(lock) {
            check(continuation == null) { "Выбор файла уже выполняется" }
            continuation = pending
            launcher
        }
        pending.invokeOnCancellation {
            synchronized(lock) { if (continuation === pending) continuation = null }
        }
        if (currentLauncher == null) {
            synchronized(lock) { if (continuation === pending) continuation = null }
            pending.resume(null)
        } else {
            Handler(Looper.getMainLooper()).post {
                // Переключение профиля тоже идёт на главном потоке: отменённый запуск
                // не должен открывать старый диалог после закрытия Activity.
                val activeLauncher = synchronized(lock) {
                    if (continuation === pending && pending.isActive) launcher else null
                }
                if (activeLauncher != null) {
                    try {
                        activeLauncher.launch(suggestedName)
                    } catch (error: Exception) {
                        synchronized(lock) { if (continuation === pending) continuation = null }
                        pending.resumeWithException(error)
                    }
                }
            }
        }
    }
}
