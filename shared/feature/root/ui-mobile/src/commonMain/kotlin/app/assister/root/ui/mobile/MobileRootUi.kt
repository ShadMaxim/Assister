package app.assister.root.ui.mobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.board.api.ArchiveUi
import app.assister.board.api.BoardUi
import app.assister.inbox.api.InboxUi
import app.assister.quickadd.api.QuickAddUi
import app.assister.root.api.RootComponent
import app.assister.root.api.RootUi
import app.assister.search.api.SearchUi
import app.assister.settings.api.SettingsUi
import app.assister.voice.api.VoiceUi
import app.assister.week.api.MyWeekUi
import app.assister.weekarchive.api.WeekArchiveUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

/** Телефонная оболочка: нижняя навигация и список проектов; экраны фич приходят через их контракты. */
@ContributesBinding(AppScope::class)
class MobileRootUi(
    internal val board: BoardUi,
    internal val archive: ArchiveUi,
    internal val myWeek: MyWeekUi,
    internal val inbox: InboxUi,
    internal val search: SearchUi,
    internal val sync: app.assister.sync.api.SyncUi,
    internal val settings: SettingsUi,
    internal val voice: VoiceUi,
    internal val weekArchive: WeekArchiveUi,
    internal val quickAdd: QuickAddUi,
) : RootUi {
    @Composable
    override fun Content(component: RootComponent, modifier: Modifier) {
        RootContent(component, this, modifier)
    }
}
