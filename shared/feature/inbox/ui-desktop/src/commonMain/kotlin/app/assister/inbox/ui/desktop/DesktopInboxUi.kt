package app.assister.inbox.ui.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DesktopInboxUi : InboxUi {
    @Composable
    override fun Content(component: InboxComponent, modifier: Modifier) {
        InboxContent(component, modifier)
    }
}
