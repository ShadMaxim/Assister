package app.assister.board.api

import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

/** Доска проекта: список проектов, колонки и карточки выбранного проекта. */
interface BoardComponent {
    val uiState: StateFlow<BoardUiState>

    fun onIntent(intent: BoardIntent)

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext): BoardComponent
    }
}

sealed interface BoardIntent {
    data class SelectProject(val projectId: String) : BoardIntent

    data class CreateProject(val name: String) : BoardIntent

    data class AddColumn(val title: String) : BoardIntent

    data class AddCard(val columnId: String, val title: String) : BoardIntent

    data class SetCardDone(val cardId: String, val isDone: Boolean) : BoardIntent
}
