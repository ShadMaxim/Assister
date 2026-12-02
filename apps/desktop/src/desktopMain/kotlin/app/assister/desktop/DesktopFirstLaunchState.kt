package app.assister.desktop

import app.assister.core.database.DesktopDataDirectory
import java.nio.file.Files
import java.util.prefs.Preferences

/** Отдельный от системных настроек признак завершённого onboarding локального профиля. */
internal class DesktopFirstLaunchState(
    private val preferences: Preferences = Preferences.userRoot().node("app/assister/profile"),
    private val hasExistingLocalProfile: () -> Boolean = { Files.exists(DesktopDataDirectory.databaseFile()) || Files.exists(DesktopDataDirectory.prototypeFile()) },
) {
    fun isComplete(): Boolean = preferences.getBoolean(COMPLETE, false)
    fun complete() { preferences.putBoolean(COMPLETE, true) }
    fun shouldShowWelcome(): Boolean = !isComplete() && !hasExistingLocalProfile()
    fun adoptExistingProfileIfNeeded() { if (!isComplete() && hasExistingLocalProfile()) complete() }
    private companion object { const val COMPLETE = "welcome_complete" }
}
