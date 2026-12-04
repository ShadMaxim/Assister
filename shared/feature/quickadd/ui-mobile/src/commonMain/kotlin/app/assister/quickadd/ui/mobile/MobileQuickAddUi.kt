package app.assister.quickadd.ui.mobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.quickadd.api.QuickAddComponent
import app.assister.quickadd.api.QuickAddUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class MobileQuickAddUi : QuickAddUi {
    @Composable
    override fun Content(component: QuickAddComponent, modifier: Modifier) {
        QuickAddDialog(component)
    }
}
