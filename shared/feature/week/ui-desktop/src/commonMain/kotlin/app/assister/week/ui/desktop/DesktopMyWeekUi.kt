package app.assister.week.ui.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.week.api.MyWeekComponent
import app.assister.week.api.MyWeekUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DesktopMyWeekUi : MyWeekUi {
    @Composable
    override fun Content(component: MyWeekComponent, modifier: Modifier) {
        MyWeekContent(component, modifier)
    }
}
