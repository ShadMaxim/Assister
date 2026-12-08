package app.assister.search.api

import app.assister.core.render.Renderer
import androidx.compose.runtime.Immutable
import app.assister.board.api.ProjectColor
import app.assister.board.api.UndoNoticeItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

interface SearchComponent {
    val uiState: StateFlow<SearchUiState>
    fun onIntent(intent: SearchIntent)

    fun interface Factory {
        /**
         * Навигацией владеет родитель: [onOpen] открывает выбранный результат, [onDismiss] закрывает поиск,
         * [onEditCommand] переносит текстовую команду в быстрый ввод.
         */
        operator fun invoke(
            componentContext: ComponentContext,
            projectId: String?,
            projectName: String?,
            onOpen: (SearchDestination) -> Unit,
            onDismiss: () -> Unit,
            onEditCommand: (String) -> Unit,
        ): SearchComponent
    }
}

/** Куда ведёт результат поиска. Идентификаторы — строки, как во всех контрактах фич. */
sealed interface SearchDestination {
    /** Доска проекта; [cardId] — карточка, которую открыть. */
    data class Board(val projectId: String, val cardId: String? = null) : SearchDestination

    /** Архив закрытой недели проекта с выбранной карточкой; [weekStart] — дата понедельника `ГГГГ-ММ-ДД`. */
    data class WeekArchive(val projectId: String, val projectName: String, val weekStart: String, val cardId: String) : SearchDestination

    data class Inbox(val cardId: String) : SearchDestination

    data class InboxArchive(val weekStart: String, val cardId: String) : SearchDestination

    /** Список архивных проектов с выбранным проектом. */
    data class ArchivedProjects(val projectId: String) : SearchDestination
}

sealed interface SearchIntent {
    /** Esc, «Назад» или щелчок вне поиска: сначала закрывает редактор дедлайна, во время сохранения ничего не делает. */
    data object Dismiss : SearchIntent
    data class EditQuery(val text: String) : SearchIntent
    data object ToggleArchive : SearchIntent
    data object ToggleActive : SearchIntent
    data object Retry : SearchIntent
    data class MoveSelection(val offset: Int) : SearchIntent
    data object OpenSelection : SearchIntent
    data object EditTextCommand : SearchIntent
    data class SelectItem(val id: String) : SearchIntent
    data class OpenItem(val id: String) : SearchIntent
    data class RunCommand(val id: String, val command: SearchCommand) : SearchIntent
    data class EditDeadline(val text: String) : SearchIntent
    data class SaveDeadline(val clear: Boolean = false) : SearchIntent
    data object CancelDeadline : SearchIntent
    data class Undo(val id: Long) : SearchIntent
}

enum class SearchCommand { ToggleDone, MoveNext, EditDeadline, Open }

@Immutable
data class SearchCommandItem(val command: SearchCommand, val label: String)

@Immutable
data class SearchDeadlineEditor(val cardTitle: String, val draft: String, val hasDeadline: Boolean, val invalid: Boolean)

@Immutable
data class SearchUiState(
    val query: String = "",
    val projectScoped: Boolean = false,
    val projectName: String? = null,
    val textCommand: String? = null,
    val includeArchive: Boolean = false,
    val includeActive: Boolean = true,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val items: ImmutableList<SearchItem> = persistentListOf(),
    val selectedId: String? = null,
    val archiveHint: String? = null,
    val commands: ImmutableList<SearchCommandItem> = persistentListOf(),
    val deadlineEditor: SearchDeadlineEditor? = null,
    val saving: Boolean = false,
    val actionError: String? = null,
    val undoNotice: UndoNoticeItem? = null,
)

@Immutable
data class SearchItem(
    val id: String,
    val title: String,
    val titleMatches: ImmutableList<IntRange>,
    val metadata: String,
    val projectColor: ProjectColor?,
    val isProject: Boolean,
    val isDone: Boolean,
)

/** Поиск и команды. */
interface SearchUi : Renderer<SearchComponent>
