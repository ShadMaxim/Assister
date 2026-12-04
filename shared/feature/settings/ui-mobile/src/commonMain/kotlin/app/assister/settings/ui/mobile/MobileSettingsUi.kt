package app.assister.settings.ui.mobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.settings.api.SettingsComponent
import app.assister.settings.api.SettingsUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class MobileSettingsUi : SettingsUi {
    @Composable
    override fun Content(component: SettingsComponent, modifier: Modifier) {
        SettingsContent(component, modifier)
    }
}
