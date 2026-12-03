package app.assister.core.platform.impl

import app.assister.core.platform.HostOs
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

@BindingContainer
@ContributesTo(AppScope::class)
object DesktopPlatformBindings {
    @Provides
    fun hostOs(): HostOs = hostOsOf(System.getProperty("os.name"))
}

/** Desktop JVM работает на macOS и Windows; остальные системы считаются Linux. */
internal fun hostOsOf(osName: String): HostOs = when {
    osName.startsWith("Windows", ignoreCase = true) -> HostOs.Windows
    osName.startsWith("Mac", ignoreCase = true) -> HostOs.MacOs
    else -> HostOs.Linux
}
