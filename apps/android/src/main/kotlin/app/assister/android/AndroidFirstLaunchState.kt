package app.assister.android

import android.content.Context
import app.assister.core.platform.AppDirectories
import java.io.File

/** Состояние локального onboarding; существующий профиль автоматически считается завершённым. */
internal class AndroidFirstLaunchState(context: Context, private val directories: AppDirectories) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun shouldShowWelcome(): Boolean = !isComplete() && !File(directories.databaseFile).exists()

    fun complete() {
        preferences.edit().putBoolean(COMPLETE, true).apply()
    }

    private fun isComplete(): Boolean = preferences.getBoolean(COMPLETE, false)

    private companion object {
        const val PREFERENCES = "assister_profile"
        const val COMPLETE = "welcome_complete"
    }
}
