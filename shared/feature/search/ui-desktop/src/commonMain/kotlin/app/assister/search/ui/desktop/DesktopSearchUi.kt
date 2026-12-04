package app.assister.search.ui.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.search.api.SearchComponent
import app.assister.search.api.SearchUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DesktopSearchUi : SearchUi {
    @Composable
    override fun Content(component: SearchComponent, modifier: Modifier) {
        SearchDialog(component)
    }
}
