package app.assister.board.api

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList

@Immutable
sealed interface BoardUiState {
    data object Loading : BoardUiState

    /** [board] пуст, пока у пользователя нет ни одного проекта. */
    @Immutable
    data class Content(
        val weekLabel: String,
        val projects: ImmutableList<ProjectItem>,
        val board: BoardItem?,
    ) : BoardUiState
}

@Immutable
data class ProjectItem(
    val id: String,
    val name: String,
    val isSelected: Boolean,
)

@Immutable
data class BoardItem(
    val projectName: String,
    /** Выполнено из текущей недели, например «3/7». */
    val progressLabel: String,
    val columns: ImmutableList<ColumnItem>,
)

@Immutable
data class ColumnItem(
    val id: String,
    val title: String,
    val counter: String,
    /** Доля выполненного — только у текущей недели. */
    val progress: Float?,
    val cards: ImmutableList<CardItem>,
)

@Immutable
data class CardItem(
    val id: String,
    val title: String,
    val isDone: Boolean,
)
