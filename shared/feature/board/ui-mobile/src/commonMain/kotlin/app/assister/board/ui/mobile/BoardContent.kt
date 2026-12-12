package app.assister.board.ui.mobile

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import app.assister.board.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.assister.board.api.*

@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun BoardContent(component: BoardComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    // Системное «назад» сначала закрывает открытую карточку; когда можно закрыть, решает компонент.
    BackHandler(enabled = (state as? BoardUiState.Content)?.selectedCard != null) { component.onIntent(BoardIntent.Back) }
    BoardScreen(
        state = state,
        onIntent = component::onIntent,
        onProjects = { component.onIntent(BoardIntent.ShowProjectList) },
        onSearch = { component.onIntent(BoardIntent.ShowSearch) },
        onQuickAdd = { component.onIntent(BoardIntent.ShowQuickAdd) },
        onCommentVoice = { draft, onText -> component.onIntent(BoardIntent.DictateComment(draft, onText)) },
        modifier = modifier,
    )
}

// A position is expressed as the card before which the item is inserted, or null for the end.
internal fun nextCardAfter(cards: List<CardItem>, movingId: String, targetId: String): String? {
    val remaining = cards.filterNot { it.id == movingId }
    val index = remaining.indexOfFirst { it.id == targetId }
    return if (index < 0) null else remaining.getOrNull(index + 1)?.id
}
