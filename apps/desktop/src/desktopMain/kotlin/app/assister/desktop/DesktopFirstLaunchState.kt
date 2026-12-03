package app.assister.desktop

import app.assister.core.platform.AppDirectories
import java.nio.file.Files
import java.nio.file.Path
import java.util.prefs.Preferences

/** Отдельный от системных настроек признак завершённого onboarding локального профиля. */
internal class DesktopFirstLaunchState(
    private val preferences: Preferences = Preferences.userRoot().node("app/assister/profile"),
    private val hasExistingLocalProfile: () -> Boolean,
) {
    /** Существующий профиль — рабочая база или база прототипа в каталоге данных. */
    constructor(directories: AppDirectories) : this(
        hasExistingLocalProfile = {
            listOfNotNull(directories.databaseFile, directories.prototypeFile).any { Files.exists(Path.of(it)) }
        },
    )

    fun isComplete(): Boolean = preferences.getBoolean(COMPLETE, false)
    fun complete() { preferences.putBoolean(COMPLETE, true) }
    fun shouldShowWelcome(): Boolean = !isComplete() && !hasExistingLocalProfile()
    fun adoptExistingProfileIfNeeded() { if (!isComplete() && hasExistingLocalProfile()) complete() }
    private companion object { const val COMPLETE = "welcome_complete" }
}
