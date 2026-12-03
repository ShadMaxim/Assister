package app.assister.android

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import app.assister.domain.api.export.AppVersionProvider
import app.assister.domain.api.export.ExportFilePicker
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class AndroidAppVersionProvider(private val context: Context) : AppVersionProvider {
    override fun version(): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "dev"
}

/** Выбор файла через Storage Access Framework подключается вместе с настройками Android (A15); до этого выгрузка отменяется. */
@ContributesBinding(AppScope::class)
class AndroidExportFilePicker : ExportFilePicker {
    private var launcher: ActivityResultLauncher<String>? = null
    private var continuation: kotlin.coroutines.Continuation<String?>? = null

    fun register(activity: ComponentActivity) {
        launcher = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            continuation?.resume(uri?.toString())
            continuation = null
        }
    }

    override suspend fun pick(suggestedName: String): String? = suspendCancellableCoroutine { continuation ->
        check(this.continuation == null) { "Экспорт профиля уже выполняется" }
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
