package app.assister.core.system.impl

import java.util.prefs.Preferences

/** Локальные настройки интеграции с системой. На macOS и Windows хранятся одинаково в `java.util.prefs`. */
internal interface DesktopSystemPreferences {
    fun backgroundModeEnabled(): Boolean
    fun setBackgroundModeEnabled(enabled: Boolean)
    fun hotKeyEnabled(): Boolean
    fun setHotKeyEnabled(enabled: Boolean)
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

    override fun hotKeyEnabled(): Boolean = preferences.getBoolean(HOT_KEY_ENABLED, true)

    override fun setHotKeyEnabled(enabled: Boolean) {
        preferences.putBoolean(HOT_KEY_ENABLED, enabled)
    }

    override fun launchAtLoginEnabled(): Boolean = preferences.getBoolean(LAUNCH_AT_LOGIN, false)

    override fun setLaunchAtLoginEnabled(enabled: Boolean) {
        preferences.putBoolean(LAUNCH_AT_LOGIN, enabled)
    }

    private companion object {
        const val HOT_KEY_ENABLED = "global_hot_key_enabled"
        const val BACKGROUND_MODE = "background_mode"
        const val LAUNCH_AT_LOGIN = "launch_at_login"
    }
}
