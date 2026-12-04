package app.assister.quickadd.api

import app.assister.core.render.Renderer
import androidx.compose.runtime.Immutable
import com.arkivanov.decompose.ComponentContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow

interface QuickAddComponent {
    val uiState: StateFlow<QuickAddUiState>
    fun onIntent(intent: QuickAddIntent)

    /** [activeProjectId] — проект, подставляемый по умолчанию; [onClose] вызывается при закрытии диалога. */
    fun interface Factory {
        fun create(componentContext: ComponentContext, activeProjectId: String?, onClose: () -> Unit): QuickAddComponent
    }
}

sealed interface QuickAddIntent {
    data class EditText(val text: String) : QuickAddIntent
    data class ToggleChip(val kind: QuickAddChipKind) : QuickAddIntent
    /** [projectId] = null выбирает «Входящие». */
    data class ChooseProject(val projectId: String?) : QuickAddIntent
    data class ChooseColumn(val columnId: String) : QuickAddIntent
    data class EditDeadline(val text: String) : QuickAddIntent
    /** Явный выбор карточки для «Отметь выполненной …». */
    data class ConfirmCompletion(val cardId: String) : QuickAddIntent
    data object Submit : QuickAddIntent
    data class Undo(val id: Long) : QuickAddIntent
    data object Dismiss : QuickAddIntent
}

enum class QuickAddChipKind { Project, Column, Deadline }

enum class QuickAddTokenKind { Project, Date }

@Immutable
data class QuickAddToken(val kind: QuickAddTokenKind, val start: Int, val end: Int)

@Immutable
data class QuickAddOption(val id: String?, val label: String, val selected: Boolean)

/** Чип назначения. [options] пуст для дедлайна, который редактируется текстом [draft]. */
@Immutable
data class QuickAddChip(
    val kind: QuickAddChipKind,
    val key: String,
    val value: String,
    val options: ImmutableList<QuickAddOption> = persistentListOf(),
    val draft: String? = null,
    val expanded: Boolean = false,
    val enabled: Boolean = true,
)

@Immutable
data class QuickAddCandidate(val id: String, val title: String, val place: String)

/** Результат добавления: [undoId] есть только у карточки. */
@Immutable
data class QuickAddResult(val message: String, val destination: String?, val undoId: Long?, val busy: Boolean = false, val undone: Boolean = false)

@Immutable
data class QuickAddUiState(
    val text: String = "",
    val tokens: ImmutableList<QuickAddToken> = persistentListOf(),
    val chips: ImmutableList<QuickAddChip> = persistentListOf(),
    /** Подсказка под чипами: ошибка разбора или пояснение по умолчанию. */
    val message: String? = null,
    val isError: Boolean = false,
    val candidates: ImmutableList<QuickAddCandidate> = persistentListOf(),
    val result: QuickAddResult? = null,
    val submitting: Boolean = false,
)

/** «Быстро добавить» на телефоне; на desktop это отдельное окно приложения. */
interface QuickAddUi : Renderer<QuickAddComponent>
