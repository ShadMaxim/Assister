package app.assister.week.ui.mobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.week.api.MyWeekComponent
import app.assister.week.api.MyWeekUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class MobileMyWeekUi : MyWeekUi {
    @Composable
    override fun Content(component: MyWeekComponent, modifier: Modifier) {
        MyWeekContent(component, modifier)
    }
}
