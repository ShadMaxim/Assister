package app.assister.desktop

import java.util.prefs.Preferences

/** Локальные настройки macOS; UI их редактирования подключается в L04. */
internal interface DesktopAppPreferences {
    fun backgroundModeEnabled(): Boolean
    fun setBackgroundModeEnabled(enabled: Boolean)
    fun launchAtLoginEnabled(): Boolean
    fun setLaunchAtLoginEnabled(enabled: Boolean)
}

internal class MacDesktopAppPreferences : DesktopAppPreferences {
    private val preferences = Preferences.userRoot().node("app/assister/desktop")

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

internal class WindowsDesktopAppPreferences : DesktopAppPreferences {
    private val preferences = Preferences.userRoot().node("app/assister/desktop")
    override fun backgroundModeEnabled(): Boolean = preferences.getBoolean(BACKGROUND_MODE, true)
    override fun setBackgroundModeEnabled(enabled: Boolean) { preferences.putBoolean(BACKGROUND_MODE, enabled) }
    override fun launchAtLoginEnabled(): Boolean = preferences.getBoolean(LAUNCH_AT_LOGIN, false)
    override fun setLaunchAtLoginEnabled(enabled: Boolean) { preferences.putBoolean(LAUNCH_AT_LOGIN, enabled) }

    private companion object {
        const val BACKGROUND_MODE = "background_mode"
        const val LAUNCH_AT_LOGIN = "launch_at_login"
    }
}

internal enum class MainWindowCloseAction { Hide, Exit }

internal fun mainWindowCloseAction(backgroundModeEnabled: Boolean): MainWindowCloseAction =
    if (backgroundModeEnabled) MainWindowCloseAction.Hide else MainWindowCloseAction.Exit
