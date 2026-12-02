package app.assister.android

import android.content.Context
import app.assister.domain.api.export.AppVersionProvider
import app.assister.domain.api.export.ExportFilePicker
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
    override suspend fun pick(suggestedName: String): String? = null
}
