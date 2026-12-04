package app.assister.board.ui.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardUi
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DesktopBoardUi : BoardUi {
    @Composable
    override fun Content(component: BoardComponent, modifier: Modifier) {
        BoardContent(component, modifier)
    }
}
