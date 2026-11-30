package app.assister.root.api

import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

interface WeekArchiveComponent {
    val uiState: StateFlow<WeekArchiveState>
    fun selectWeek(start: String)
    fun moveWeek(offset: Int)
    fun interface Factory {
        fun create(componentContext: ComponentContext, projectId: String, projectName: String, initialWeek: String?): WeekArchiveComponent
    }
}

data class WeekArchiveState(
    val projectName: String,
    val weeks: List<WeekArchiveItem> = emptyList(),
    val selectedWeek: String? = null,
    val cards: List<WeekArchiveCard> = emptyList(),
    val loading: Boolean = true,
    val error: Boolean = false,
)

data class WeekArchiveItem(val start: String, val dates: String, val archived: Int, val carried: Int, val raised: Int)
data class WeekArchiveCard(val id: String, val title: String, val doneAt: String?, val carryCount: Int)
