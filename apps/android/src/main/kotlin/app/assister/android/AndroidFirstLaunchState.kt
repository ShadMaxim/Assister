package app.assister.android

import android.content.Context
import app.assister.core.database.AndroidDataDirectory

/** Состояние локального onboarding; существующий профиль автоматически считается завершённым. */
internal class AndroidFirstLaunchState(private val context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun shouldShowWelcome(): Boolean = !isComplete() && !AndroidDataDirectory.databaseFile(context).exists()

    fun complete() {
        preferences.edit().putBoolean(COMPLETE, true).apply()
    }

    private fun isComplete(): Boolean = preferences.getBoolean(COMPLETE, false)

    private companion object {
        const val PREFERENCES = "assister_profile"
        const val COMPLETE = "welcome_complete"
    }
}
