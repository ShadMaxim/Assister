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
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Выбор места через Storage Access Framework. Activity регистрирует лаунчер при создании,
 * поэтому экземпляр один на приложение: иначе сторы получали бы копию без лаунчера.
 * Сейчас пикер нужен только для JSON-выгрузки профиля, отсюда тип документа.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidFilePicker : FilePicker {
    private var launcher: ActivityResultLauncher<String>? = null
    private var continuation: Continuation<String?>? = null

    fun register(activity: ComponentActivity) {
        launcher = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            continuation?.resume(uri?.toString())
            continuation = null
        }
    }

    override suspend fun pickSaveLocation(suggestedName: String): String? = suspendCancellableCoroutine { continuation ->
        check(this.continuation == null) { "Выбор файла уже выполняется" }
        this.continuation = continuation
        val currentLauncher = launcher
        if (currentLauncher != null) {
            Handler(Looper.getMainLooper()).post { currentLauncher.launch(suggestedName) }
        } else {
            this.continuation = null
            continuation.resume(null)
        }
        continuation.invokeOnCancellation { if (this.continuation === continuation) this.continuation = null }
    }
}
