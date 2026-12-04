package app.assister.weekarchive.ui.mobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.weekarchive.api.WeekArchiveComponent
import app.assister.weekarchive.api.WeekArchiveUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class MobileWeekArchiveUi : WeekArchiveUi {
    @Composable
    override fun Content(component: WeekArchiveComponent, modifier: Modifier) {
        WeekArchiveContent(component, modifier)
    }
}
