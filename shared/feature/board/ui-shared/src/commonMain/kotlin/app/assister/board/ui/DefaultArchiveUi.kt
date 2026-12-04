package app.assister.board.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.board.api.ArchiveComponent
import app.assister.board.api.ArchiveUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DefaultArchiveUi : ArchiveUi {
    @Composable
    override fun Content(component: ArchiveComponent, options: String?, modifier: Modifier) {
        ArchiveContent(component, modifier, selectedProjectId = options)
    }
}
