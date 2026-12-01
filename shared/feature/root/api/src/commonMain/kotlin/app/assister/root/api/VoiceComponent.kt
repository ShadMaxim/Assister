package app.assister.root.api

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow

interface VoiceComponent {
    val uiState: StateFlow<VoiceUiState>
    fun onIntent(intent: VoiceIntent)
}

enum class VoiceInputTarget { Command, Comment }

sealed interface VoiceIntent {
    data object Begin : VoiceIntent
    data object Stop : VoiceIntent
    data object Edit : VoiceIntent
    data class EditText(val text: String) : VoiceIntent
    data object Submit : VoiceIntent
    data class SelectCandidate(val id: String) : VoiceIntent
    data object Confirm : VoiceIntent
    data object Undo : VoiceIntent
    data object TextInput : VoiceIntent
    data object Dismiss : VoiceIntent
}

enum class VoiceStage { Checking, Ready, Requesting, Listening, Finishing, Editing, Candidates, Submitting, Result, Unavailable }
enum class VoiceTokenKind { Project, Date }

@Immutable
data class VoiceToken(val kind: VoiceTokenKind, val start: Int, val end: Int)
@Immutable
data class VoiceField(val label: String, val value: String)
@Immutable
data class VoiceCandidate(val id: String, val title: String, val place: String)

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
)
