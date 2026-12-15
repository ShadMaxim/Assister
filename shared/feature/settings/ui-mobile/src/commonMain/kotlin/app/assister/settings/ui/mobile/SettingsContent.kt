package app.assister.settings.ui.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.settings.api.SettingsComponent

@Composable
fun SettingsContent(component: SettingsComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    app.assister.settings.ui.account.DeletionWindow(state, component)
    state.logout?.let { dialog ->
        androidx.compose.ui.window.Dialog(onDismissRequest = component::cancelLogout) {
            LogoutPanel(dialog, component::cancelLogout, component::waitForSync, component::discardAndSignOut)
        }
    }
    SettingsScreen(state, component::setZone, component::setHideCompleted, component::setSpeechContextEnabled, component::exportProfile, component::retry, modifier, component::signIn, component::signOut, component::signOutEverywhere, component::startDeletion, component::register, component::recover, component::requestEmailCode)
}
