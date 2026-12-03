package app.assister.root.api

import androidx.compose.runtime.Immutable
import app.assister.board.api.ProjectColor
import app.assister.board.api.UndoNoticeItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow

interface SearchComponent {
    val uiState: StateFlow<SearchUiState>
    fun onIntent(intent: SearchIntent)
}

sealed interface SearchIntent {
    data class EditQuery(val text: String) : SearchIntent
    data object ToggleArchive : SearchIntent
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
    val textCommand: String? = null,
    val includeArchive: Boolean = false,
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
