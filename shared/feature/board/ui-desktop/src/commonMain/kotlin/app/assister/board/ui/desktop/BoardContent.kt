package app.assister.board.ui.desktop

import app.assister.board.ui.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.ui.preview.previewBoardComponent
import app.assister.board.ui.preview.previewBoardState
import app.assister.board.ui.preview.previewCardDetails
import app.assister.core.ui.preview.AssisterPreview

@Composable
fun BoardContent(component: BoardComponent, modifier: Modifier = Modifier) {
    val state by component.uiState.collectAsState()
    BoardScreen(
        state = state,
        onIntent = component::onIntent,
        onCommentVoice = { draft, onText -> component.onIntent(BoardIntent.DictateComment(draft, onText)) },
        modifier = modifier,
    )
}

@Composable
@Preview(name = "Доска проекта", widthDp = 1100, heightDp = 770)
private fun BoardContent_BoardPreview() {
    AssisterPreview(padding = 0.dp) {
        BoardContent(remember { previewBoardComponent(previewBoardState) }, Modifier.fillMaxSize())
    }
}

@Composable
@Preview(name = "Открытая карточка", widthDp = 1100, heightDp = 770)
private fun BoardContent_CardPreview() {
    AssisterPreview(padding = 0.dp) {
        BoardContent(remember { previewBoardComponent(previewBoardState.copy(selectedCard = previewCardDetails)) }, Modifier.fillMaxSize())
    }
}
