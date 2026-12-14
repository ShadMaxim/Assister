package app.assister.root.ui.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.board.api.ArchiveComponent
import app.assister.board.api.ArchiveUi
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardUi
import app.assister.inbox.api.InboxComponent
import app.assister.inbox.api.InboxUi
import app.assister.search.api.SearchComponent
import app.assister.search.api.SearchUi
import app.assister.settings.api.SettingsComponent
import app.assister.settings.api.SettingsUi
import app.assister.voice.api.VoiceComponent
import app.assister.voice.api.VoiceUi
import app.assister.week.api.MyWeekComponent
import app.assister.week.api.MyWeekUi
import app.assister.weekarchive.api.WeekArchiveComponent
import app.assister.weekarchive.api.WeekArchiveUi

/** Оболочка для превью: экраны фич живут в своих модулях, здесь на их месте пустые области. */
internal val previewDesktopRootUi = DesktopRootUi(
    sync = object : app.assister.sync.api.SyncUi {
        @Composable override fun Content(component: app.assister.sync.api.SyncComponent, options: app.assister.sync.api.SyncPlacement, modifier: Modifier) = Unit
    },
    board = object : BoardUi { @Composable override fun Content(component: BoardComponent, modifier: Modifier) = Box(modifier) },
    archive = object : ArchiveUi { @Composable override fun Content(component: ArchiveComponent, options: String?, modifier: Modifier) = Box(modifier) },
    myWeek = object : MyWeekUi { @Composable override fun Content(component: MyWeekComponent, modifier: Modifier) = Box(modifier) },
    inbox = object : InboxUi { @Composable override fun Content(component: InboxComponent, modifier: Modifier) = Box(modifier) },
    search = object : SearchUi { @Composable override fun Content(component: SearchComponent, modifier: Modifier) = Box(modifier) },
    settings = object : SettingsUi { @Composable override fun Content(component: SettingsComponent, modifier: Modifier) = Box(modifier) },
    voice = object : VoiceUi { @Composable override fun Content(component: VoiceComponent, modifier: Modifier) = Box(modifier) },
    weekArchive = object : WeekArchiveUi { @Composable override fun Content(component: WeekArchiveComponent, modifier: Modifier) = Box(modifier) },
)
