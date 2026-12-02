package app.assister.desktop

import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopFirstLaunchStateTest {
    @Test fun `new profile shows welcome until onboarding completes`() {
        val state = state(hasExistingProfile = false)

        assertTrue(state.shouldShowWelcome())
        state.complete()
        assertFalse(state.shouldShowWelcome())
    }

    @Test fun `existing profile bypasses welcome and is adopted`() {
        val state = state(hasExistingProfile = true)

        assertFalse(state.shouldShowWelcome())
        state.adoptExistingProfileIfNeeded()

        assertTrue(state.isComplete())
    }

    private fun state(hasExistingProfile: Boolean): DesktopFirstLaunchState {
        val preferences = Preferences.userRoot().node("app/assister/test/${System.nanoTime()}")
        return DesktopFirstLaunchState(preferences) { hasExistingProfile }
    }
}
