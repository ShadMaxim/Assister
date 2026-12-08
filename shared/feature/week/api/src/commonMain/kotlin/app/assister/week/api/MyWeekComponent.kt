package app.assister.week.api

import app.assister.core.render.Renderer
import androidx.compose.runtime.Immutable
import app.assister.board.api.ProjectColor
import com.arkivanov.decompose.ComponentContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow

/** «Моя неделя»: карточки текущей недели всех проектов, сгруппированные по проекту. */
interface MyWeekComponent {
    val uiState: StateFlow<MyWeekUiState>

    fun onIntent(intent: MyWeekIntent)

    fun interface Factory {
        /** [onOpenCard] открывает исходную карточку на доске её проекта. */
        operator fun invoke(componentContext: ComponentContext, onOpenCard: (projectId: String, cardId: String) -> Unit): MyWeekComponent
    }
}

sealed interface MyWeekIntent {
    data class SetCardDone(val cardId: String, val isDone: Boolean) : MyWeekIntent
    data class SelectCard(val cardId: String) : MyWeekIntent
    data class MoveSelection(val offset: Int) : MyWeekIntent
    /** Открыть карточку в проекте; `null` — выбранную. */
    data class OpenCard(val cardId: String? = null) : MyWeekIntent
    data class ToggleDone(val projectId: String) : MyWeekIntent
    data class ToggleProject(val projectId: String) : MyWeekIntent
    data class SetHideCompleted(val value: Boolean) : MyWeekIntent
    data class SplitReviewCard(val cardId: String, val title: String) : MyWeekIntent
    data class DeferReviewCard(val cardId: String) : MyWeekIntent
    data class KeepReviewCard(val cardId: String) : MyWeekIntent
    data object Retry : MyWeekIntent
}

@Immutable
sealed interface MyWeekUiState {
    data object Loading : MyWeekUiState
    data object Error : MyWeekUiState

    @Immutable
    data class Content(
        /** «W49 · 30.11–06.12 · все проекты · 12 открыто». */
        val header: String,
        val hideCompleted: Boolean,
        val groups: ImmutableList<MyWeekGroupItem>,
        val selectedCardId: String? = null,
        val summary: MyWeekSummaryItem,
        val filterBusy: Boolean = false,
        val overdueCount: Int = 0,
        val fridayReview: FridayReviewItem? = null,
    ) : MyWeekUiState
}

@Immutable
data class FridayReviewItem(val groups: ImmutableList<FridayReviewGroupItem>)

@Immutable
data class FridayReviewGroupItem(
    val projectId: String,
    val name: String,
    val color: ProjectColor,
    val cards: ImmutableList<MyWeekCardItem>,
)

@Immutable
data class MyWeekGroupItem(
    val projectId: String,
    val name: String,
    val color: ProjectColor,
    /** «3/5». */
    val progress: String,
    val cards: ImmutableList<MyWeekCardItem>,
    /** Скрытые выполненные карточки: строка «+ N выполнено» раскрывает их. */
    val hiddenDone: Int = 0,
    val expanded: Boolean = false,
    val projectExpanded: Boolean = true,
)

@Immutable
data class MyWeekCardItem(
    val id: String,
    val projectId: String,
    val title: String,
    val isDone: Boolean,
    /** Дата для строки метаданных, например «04.12.2026». */
    val deadline: String? = null,
    val isOverdue: Boolean = false,
    val checklistDone: Int = 0,
    val checklistTotal: Int = 0,
    val commentCount: Int = 0,
    val carryCount: Int = 0,
    val statusSaving: Boolean = false,
    val statusError: Boolean = false,
    val reviewBusy: Boolean = false,
    val reviewKeptInPlan: Boolean = false,
    val reviewError: Boolean = false,
)

/** Правая панель: неделя, итоги и прогресс по проектам. */
@Immutable
data class MyWeekSummaryItem(
    /** «НЕДЕЛЯ 49». */
    val weekTitle: String,
    /** «30 ноября – 6 декабря». */
    val dates: String,
    val stats: ImmutableList<MyWeekStat> = persistentListOf(),
    val projects: ImmutableList<MyWeekProjectBar> = persistentListOf(),
    val forecast: MyWeekForecastItem? = null,
    val weeklyPlan: MyWeekPlanItem? = null,
)

/** Прогноз закрытия: «ЗАКРЫТИЕ · ПН 07.12 00:00 · EUROPE/MINSK», «Через 4 д 6 ч. Если ничего не менять:» и строки итогов. */
@Immutable
data class MyWeekForecastItem(val title: String, val lead: String, val lines: ImmutableList<String>)

@Immutable
data class MyWeekStat(val value: String, val label: String)

@Immutable
data class MyWeekProjectBar(val name: String, val color: ProjectColor, val value: String, val progress: Float)

@Immutable
data class MyWeekPlanItem(
    val target: Int,
    val open: Int,
    val projects: ImmutableList<MyWeekPlanProjectItem> = persistentListOf(),
)

@Immutable
data class MyWeekPlanProjectItem(val name: String, val color: ProjectColor, val open: Int)

/** «Моя неделя». */
interface MyWeekUi : Renderer<MyWeekComponent>
