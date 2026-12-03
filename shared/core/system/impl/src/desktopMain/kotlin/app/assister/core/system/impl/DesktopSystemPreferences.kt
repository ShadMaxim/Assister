package app.assister.core.system.impl

import java.util.prefs.Preferences

/** Локальные настройки интеграции с системой. На macOS и Windows хранятся одинаково в `java.util.prefs`. */
internal interface DesktopSystemPreferences {
    fun backgroundModeEnabled(): Boolean
    fun setBackgroundModeEnabled(enabled: Boolean)
    fun launchAtLoginEnabled(): Boolean
    fun setLaunchAtLoginEnabled(enabled: Boolean)
}

internal class JavaDesktopSystemPreferences(
    private val preferences: Preferences = Preferences.userRoot().node("app/assister/desktop"),
) : DesktopSystemPreferences {
    override fun backgroundModeEnabled(): Boolean = preferences.getBoolean(BACKGROUND_MODE, true)

    override fun setBackgroundModeEnabled(enabled: Boolean) {
        preferences.putBoolean(BACKGROUND_MODE, enabled)
    }

    override fun launchAtLoginEnabled(): Boolean = preferences.getBoolean(LAUNCH_AT_LOGIN, false)

    override fun setLaunchAtLoginEnabled(enabled: Boolean) {
        preferences.putBoolean(LAUNCH_AT_LOGIN, enabled)
    }

    private companion object {
        const val BACKGROUND_MODE = "background_mode"
        const val LAUNCH_AT_LOGIN = "launch_at_login"
    }
}
