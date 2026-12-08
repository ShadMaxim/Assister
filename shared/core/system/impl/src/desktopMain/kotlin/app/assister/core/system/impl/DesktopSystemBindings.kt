package app.assister.core.system.impl

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.platform.HostOs
import app.assister.core.system.DeadlineReminders
import kotlin.time.Clock
import app.assister.core.system.BackgroundMode
import app.assister.core.system.GlobalHotKey
import app.assister.core.system.LaunchAtLogin
import app.assister.core.system.impl.macos.MacGlobalHotKey
import app.assister.core.system.impl.macos.MacLoginItemService
import app.assister.core.system.impl.windows.WindowsGlobalHotKey
import app.assister.core.system.impl.windows.WindowsLoginItemService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * Реализация выбирается по [HostOs] один раз на запуск; состояние живёт столько же, сколько приложение.
 * Настройки фонового режима и автозапуска лежат в общем узле `java.util.prefs`.
 */
@BindingContainer
@ContributesTo(AppScope::class)
object DesktopSystemBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun deadlineReminders(hostOs: HostOs, clock: Clock, dispatchers: AppDispatchers): DeadlineReminders =
        DesktopDeadlineReminders(hostOs, clock, dispatchers)

    @Provides
    @SingleIn(AppScope::class)
    fun launchAtLogin(hostOs: HostOs, dispatchers: AppDispatchers): LaunchAtLogin =
        when (hostOs) {
            HostOs.MacOs -> DesktopLaunchAtLogin(JavaDesktopSystemPreferences(), MacLoginItemService(), dispatchers.io)
            HostOs.Windows -> DesktopLaunchAtLogin(JavaDesktopSystemPreferences(), WindowsLoginItemService(), dispatchers.io)
            HostOs.Linux, HostOs.Android -> UnsupportedLaunchAtLogin
        }

    @Provides
    @SingleIn(AppScope::class)
    fun backgroundMode(hostOs: HostOs): BackgroundMode = when (hostOs) {
        HostOs.MacOs, HostOs.Windows -> DesktopBackgroundMode(JavaDesktopSystemPreferences())
        HostOs.Linux, HostOs.Android -> UnsupportedBackgroundMode
    }

    @Provides
    @SingleIn(AppScope::class)
    fun globalHotKey(hostOs: HostOs): GlobalHotKey = when (hostOs) {
        HostOs.MacOs -> MacGlobalHotKey()
        HostOs.Windows -> WindowsGlobalHotKey()
        HostOs.Linux, HostOs.Android -> UnsupportedGlobalHotKey
    }
}
