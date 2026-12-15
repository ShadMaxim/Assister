package app.assister.sync.api

import app.assister.core.render.RendererWithOptions
import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

interface SyncComponent {
    val uiState: StateFlow<SyncUiState>
    fun onIntent(intent: SyncIntent)
    fun setWindowVisible(visible: Boolean) = Unit
    fun interface Factory {
        operator fun invoke(context: ComponentContext, settings: () -> Unit): SyncComponent
    }
}

enum class SyncPlacement { Status, Settings, Dialog }
interface SyncUi : RendererWithOptions<SyncComponent, SyncPlacement>

sealed interface SyncIntent {
    data class SetAutomatic(val enabled: Boolean) : SyncIntent
    data object PreviewImport : SyncIntent
    data object ConfirmImport : SyncIntent
    data object DiscardRejectedImport : SyncIntent
    data object CancelImport : SyncIntent
    data object Open : SyncIntent
    data object Close : SyncIntent
    data object History : SyncIntent
    data object Settings : SyncIntent
    data class ShowConflict(val id: String) : SyncIntent
    data class DecideWeek(val operationId: String, val move: Boolean) : SyncIntent
    data object DismissConflict : SyncIntent
    data class CreateCard(val operationId: String) : SyncIntent
    data class Send(val operation: String? = null) : SyncIntent
}

enum class SyncTone { Neutral, Ok, Waiting, Error }
data class ChangeItem(val id: String, val title: String, val action: String, val time: String, val error: String?, val retry: Boolean,
    val conflict: ConflictItem? = null,
    val week: WeekItem? = null,
)
data class WeekItem(val original: String, val destination: String, val monday: String, val seen: Boolean)
data class ConflictItem(val text: String?, val deleted: String, val seen: Boolean, val created: Boolean)
data class SessionItem(val id: Long, val time: String, val result: String, val counts: String)
data class ImportPreview(val names: List<String>, val cards: Int, val weeks: Int)
data class SyncUiState(
    val label: String = "Проверка синхронизации…",
    val tone: SyncTone = SyncTone.Neutral,
    val detail: String = "",
    val email: String? = null,
    val revision: Long? = null,
    val lastSuccess: String? = null,
    val changes: List<ChangeItem> = emptyList(),
    val sessions: List<SessionItem> = emptyList(),
    val sendLabel: String? = null,
    val needsLogin: Boolean = false,
    val automatic: Boolean = false,
    val refreshOnly: Boolean = false,
    val busy: Boolean = false,
    val open: Boolean = false,
    val history: Boolean = false,
    val selected: ChangeItem? = null,
    val resolving: Boolean = false,
    val confirmInbox: Boolean = false,
    val conflictError: String? = null,
    val canImport: Boolean = false,
    val canDiscardImport: Boolean = false,
    val importBusy: Boolean = false,
    val preview: ImportPreview? = null,
    val importMessage: String? = null,
    val importNotice: String? = null,
)
