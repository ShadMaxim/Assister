package app.assister.core.platform.impl

import app.assister.core.platform.AppInfo
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

/** Версию в пакет записывает jpackage; при запуске из Gradle её нет. */
@ContributesBinding(AppScope::class)
class DesktopAppInfo : AppInfo {
    override val version: String = System.getProperty("jpackage.app-version") ?: "dev"
}
