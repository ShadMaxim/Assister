package app.assister.board.api

import app.assister.core.render.Renderer
import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

/** Доска проекта: список проектов, колонки и карточки выбранного проекта. */
interface BoardComponent {
    val uiState: StateFlow<BoardUiState>

    fun onIntent(intent: BoardIntent)

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, navigation: BoardNavigation): BoardComponent
    }
}

/** Переходы, которые экран доски запрашивает у корня навигации. */
interface BoardNavigation {
    fun showProjectList()
    fun showSearch()
    fun showQuickAdd()

    /** Диктовка комментария: [onText] получает распознанный текст для черновика. */
    fun showCommentVoice(initialText: String, onText: (String) -> Unit)
}

sealed interface BoardIntent {
    data class OpenCard(val cardId: String) : BoardIntent

    data object CloseCard : BoardIntent

    /** Системное «назад» на телефоне: закрывает открытую карточку, если она не сохраняется. */
    data object Back : BoardIntent

    /** Переходы через корень навигации — см. [BoardNavigation]. */
    data object ShowProjectList : BoardIntent
    data object ShowSearch : BoardIntent
    data object ShowQuickAdd : BoardIntent
    class DictateComment(val initialText: String, val onText: (String) -> Unit) : BoardIntent

    /** Выбрать проект и открыть его карточку после загрузки доски. */
    data class OpenProjectCard(val projectId: String, val cardId: String) : BoardIntent

    data class Undo(val id: Long) : BoardIntent
    data class DismissUndo(val id: Long) : BoardIntent
    data class DismissWeekSummary(val weekStart: String) : BoardIntent

    data class SetHideCompleted(val value: Boolean) : BoardIntent

    data object RetryFilter : BoardIntent

    data object RetryProjects : BoardIntent

    data object RetryBoard : BoardIntent

    data class SelectProject(val projectId: String) : BoardIntent

    data object ObserveProjectProgress : BoardIntent

    data object OpenProjectDialog : BoardIntent

    data object CloseProjectDialog : BoardIntent

    data class CreateProject(val name: String, val color: ProjectColor, val isPinned: Boolean) : BoardIntent

    data class ArchiveProject(val projectId: String) : BoardIntent

    data class SetProjectColor(val projectId: String, val color: ProjectColor) : BoardIntent

    data class SetProjectPinned(val projectId: String, val isPinned: Boolean) : BoardIntent

    data class MoveCard(val cardId: String, val targetColumnId: String, val beforeCardId: String?) : BoardIntent

    data class MoveColumn(val columnId: String, val beforeColumnId: String?) : BoardIntent

    data class DeleteColumn(val columnId: String) : BoardIntent

    data class RenameColumn(val columnId: String, val title: String) : BoardIntent

    data class AddColumn(val title: String) : BoardIntent

    data class AddCard(val columnId: String, val title: String) : BoardIntent

    data class AddCardComment(val cardId: String, val text: String) : BoardIntent

    data class AddCardLink(val cardId: String, val title: String, val url: String) : BoardIntent
    data class EditCardLink(val id: String, val title: String, val url: String) : BoardIntent
    data class DeleteCardLink(val id: String) : BoardIntent

    data class CreateAndAssignLabel(val cardId: String, val name: String) : BoardIntent
    data class SetLabelAssigned(val cardId: String, val labelId: String, val assigned: Boolean) : BoardIntent

    data class AddChecklistItem(val cardId: String, val title: String) : BoardIntent
    data class RenameChecklistItem(val itemId: String, val title: String) : BoardIntent
    data class SetChecklistItemDone(val itemId: String, val isDone: Boolean) : BoardIntent
    data class DeleteChecklistItem(val itemId: String) : BoardIntent

    data class SetCardTitle(val cardId: String, val title: String) : BoardIntent

    data class SetCardDescription(val cardId: String, val description: String) : BoardIntent

    data class SetCardDeadline(val cardId: String, val deadline: String?) : BoardIntent

    data class DeleteCard(val cardId: String) : BoardIntent

    data class SetCardDone(val cardId: String, val isDone: Boolean) : BoardIntent
}

/** Экран доски: реализации для desktop и телефона лежат в `board:ui-desktop` и `board:ui-mobile`. */
interface BoardUi : Renderer<BoardComponent>
