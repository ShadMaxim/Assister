package app.assister.weekarchive.api

import app.assister.core.render.Renderer
import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.flow.StateFlow

interface WeekArchiveComponent {
    val uiState: StateFlow<WeekArchiveState>
    fun selectWeek(start: String)
    fun moveWeek(offset: Int)
    fun selectCard(id: String)
    fun moveCard(offset: Int)
    /** Вернуть выбранную карточку в работу (кнопка и ⇧R). */
    fun returnCard()

    /** Закрыть архив: родитель решает, куда вернуться. */
    fun close()
    fun interface Factory {
        fun create(
            componentContext: ComponentContext,
            projectId: String,
            projectName: String,
            initialWeek: String?,
            initialCardId: String?,
            onClose: () -> Unit,
        ): WeekArchiveComponent
    }
}

data class WeekArchiveState(
    val projectName: String,
    val weeks: List<WeekArchiveItem> = emptyList(),
    val selectedWeek: String? = null,
    val cards: List<WeekArchiveCard> = emptyList(),
    val loading: Boolean = true,
    val error: Boolean = false,
    val selectedCard: String? = null,
    /** Подсказка о результате возврата для выбранной карточки, например «→ Проект · Текущая неделя, статус «Открыта»». */
    val returnHint: String? = null,
    val returnEnabled: Boolean = false,
    val returning: Boolean = false,
    val returnMessage: String? = null,
    val isInbox: Boolean = false,
)

data class WeekArchiveItem(val start: String, val dates: String, val archived: Int, val carried: Int, val raised: Int)
data class WeekArchiveCard(val id: String, val title: String, val doneAt: String?, val carryCount: Int)

/** Архив закрытых недель. */
interface WeekArchiveUi : Renderer<WeekArchiveComponent>
