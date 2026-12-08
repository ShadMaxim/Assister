package app.assister.core.system.impl

import android.content.Context
import app.assister.core.system.DeadlineReminders
import dev.zacsweers.metro.SingleIn
import app.assister.core.system.BackgroundMode
import app.assister.core.system.GlobalHotKey
import app.assister.core.system.LaunchAtLogin
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** На Android системой управляет ОС: запуска при входе, фонового значка и глобального сочетания нет. */
@BindingContainer
@ContributesTo(AppScope::class)
object AndroidSystemBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun deadlineReminders(context: Context): DeadlineReminders = AndroidDeadlineReminders(context)

    @Provides
    fun launchAtLogin(): LaunchAtLogin = UnsupportedLaunchAtLogin

    @Provides
    fun backgroundMode(): BackgroundMode = UnsupportedBackgroundMode

    @Provides
    fun globalHotKey(): GlobalHotKey = UnsupportedGlobalHotKey
}
