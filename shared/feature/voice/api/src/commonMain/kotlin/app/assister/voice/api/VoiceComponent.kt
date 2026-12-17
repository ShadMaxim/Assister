package app.assister.voice.api

import app.assister.core.render.Renderer
import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

interface VoiceComponent {
    val uiState: StateFlow<VoiceUiState>
    fun onIntent(intent: VoiceIntent)

    fun interface Factory {
        /**
         * [activeProjectId] — проект для разбора команды, [target] — команда или комментарий,
         * [onText] получает распознанный текст для быстрого ввода или черновика комментария.
         */
        operator fun invoke(
            componentContext: ComponentContext,
            activeProjectId: String?,
            target: VoiceInputTarget,
            initialText: String,
            onClose: () -> Unit,
            onText: (String) -> Unit,
        ): VoiceComponent
    }
}

enum class VoiceInputTarget { Command, Comment }

sealed interface VoiceIntent {
    data object Begin : VoiceIntent
    data object Stop : VoiceIntent
    data object Edit : VoiceIntent
    data class EditText(val text: String) : VoiceIntent
    data object Submit : VoiceIntent
    data class SelectCandidate(val id: String) : VoiceIntent
    data class ToggleBatchRow(val id: Int) : VoiceIntent
    data class EditBatchRow(val id: Int, val title: String, val project: String, val column: String) : VoiceIntent
    data object Confirm : VoiceIntent
    data object Undo : VoiceIntent
    data object TextInput : VoiceIntent
    data object Dismiss : VoiceIntent
}

enum class VoiceStage { Checking, Ready, Requesting, Listening, Finishing, Editing, Candidates, ArchiveConfirmation, Submitting, Result, Unavailable }
enum class VoiceTokenKind { Project, Date }

@Immutable
data class VoiceToken(val kind: VoiceTokenKind, val start: Int, val end: Int)
@Immutable
data class VoiceField(val label: String, val value: String)
@Immutable
data class VoiceCandidate(val id: String, val title: String, val place: String)

@Immutable
data class VoiceBatchUiRow(
    val id: Int,
    val text: String,
    val title: String,
    val project: String,
    val column: String,
    val selected: Boolean = true,
    val error: String? = null,
)

@Immutable
data class VoiceUiState(
    val stage: VoiceStage = VoiceStage.Checking,
    val title: String = "Проверяем голосовой ввод…",
    val detail: String = "",
    val text: String = "",
    val tokens: ImmutableList<VoiceToken> = persistentListOf(),
    val fields: ImmutableList<VoiceField> = persistentListOf(),
    val candidates: ImmutableList<VoiceCandidate> = persistentListOf(),
    val selectedCandidateId: String? = null,
    val canUndo: Boolean = false,
    val target: VoiceInputTarget = VoiceInputTarget.Command,
    val namingProject: Boolean = false,
    val batchRows: ImmutableList<VoiceBatchUiRow> = persistentListOf(),
)

/** Голосовая команда. */
interface VoiceUi : Renderer<VoiceComponent>

const val VOICE_EXAMPLES = """Примеры команд
Добавь купить молоко до пятницы
Создай проект Работа
Создай колонку Идеи в проекте Работа
Заверши купить молоко
Перемести проект Работа в архив"""
