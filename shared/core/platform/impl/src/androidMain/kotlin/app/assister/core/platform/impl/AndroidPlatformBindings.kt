package app.assister.core.platform.impl

import android.content.Context
import app.assister.core.platform.AppDirectories
import app.assister.core.platform.AppInfo
import app.assister.core.platform.HostOs
import app.assister.core.platform.cloudProfileDirectoryName
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import java.io.File

@BindingContainer
@ContributesTo(AppScope::class)
object AndroidPlatformBindings {
    @Provides
    fun hostOs(): HostOs = HostOs.Android
}

/** Локальный профиль во внутреннем хранилище приложения; базы прототипа на Android нет. */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidAppDirectories(private val context: Context) : AppDirectories {
    override val databaseFile: String by lazy {
        File(context.filesDir, "profiles/local/assister-room.db").also { it.parentFile?.mkdirs() }.absolutePath
    }

    override fun cloudDatabaseFile(accountId: String): String {
        val profile = File(context.filesDir, "profiles/cloud/${cloudProfileDirectoryName(accountId)}")
        return File(profile, "assister-room.db").also { it.parentFile?.mkdirs() }.absolutePath
    }

    override val prototypeFile: String? = null
}

@ContributesBinding(AppScope::class)
class AndroidAppInfo(private val context: Context) : AppInfo {
    override val version: String by lazy {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "dev"
    }
}
