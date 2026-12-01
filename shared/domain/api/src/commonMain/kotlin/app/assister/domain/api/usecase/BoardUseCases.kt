package app.assister.domain.api.usecase

import app.assister.domain.api.model.Board
import app.assister.domain.api.model.InboxColumn
import app.assister.domain.api.model.InboxDeadlineChange
import app.assister.domain.api.model.UndoAction
import app.assister.domain.api.model.UndoResult
import app.assister.domain.api.model.CardChange
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.CardLinkId
import app.assister.domain.api.model.LabelId
import app.assister.domain.api.model.ChecklistItemId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.Project
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.ProjectColor
import app.assister.domain.api.model.WeekPeriod
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.model.week.PendingWeekSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

interface ObserveLatestUndoUseCase { operator fun invoke(): Flow<UndoAction?> }
interface UndoActionUseCase { suspend operator fun invoke(id: Long): UndoResult }
interface AddVoiceCardUseCase { suspend operator fun invoke(columnId: ColumnId, title: String): CardId? }

interface ObserveProjectsUseCase {
    operator fun invoke(): Flow<List<Project>>
}

interface ObserveArchivedProjectsUseCase {
    operator fun invoke(): Flow<List<Project>>
}

interface ArchiveProjectUseCase {
    suspend operator fun invoke(projectId: ProjectId)
}

interface DeleteArchivedProjectUseCase {
    suspend operator fun invoke(projectId: ProjectId): Boolean
}

interface RestoreProjectUseCase {
    suspend operator fun invoke(projectId: ProjectId)
}

interface ObserveBoardUseCase {
    operator fun invoke(projectId: ProjectId): Flow<Board?>
}

interface CreateProjectUseCase {
    /** Пустое после обрезки пробелов имя — ошибка вызывающего кода. */
    suspend operator fun invoke(name: String, color: ProjectColor = ProjectColor.Green, isPinned: Boolean = false): ProjectId
}

interface SetProjectColorUseCase {
    suspend operator fun invoke(projectId: ProjectId, color: ProjectColor)
}

interface SetProjectPinnedUseCase {
    suspend operator fun invoke(projectId: ProjectId, isPinned: Boolean)
}

interface MoveCustomColumnUseCase {
    suspend operator fun invoke(columnId: ColumnId, beforeColumnId: ColumnId?): Boolean
}

interface DeleteCustomColumnUseCase {
    suspend operator fun invoke(columnId: ColumnId): Boolean
}

interface RenameColumnUseCase {
    suspend operator fun invoke(columnId: ColumnId, title: String): Boolean
}

interface AddColumnUseCase {
    suspend operator fun invoke(projectId: ProjectId, title: String)
}

interface MoveCardUseCase {
    suspend operator fun invoke(
        cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean = false,
    ): Boolean

    suspend fun withUndo(
        cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean = false,
    ): CardChange? = if (invoke(cardId, targetColumnId, beforeCardId, requireNextColumn)) CardChange() else null
}

interface AddCardUseCase {
    suspend operator fun invoke(columnId: ColumnId, title: String)
}

interface AddCardCommentUseCase { suspend operator fun invoke(cardId: CardId, text: String): Boolean }

interface AddCardLinkUseCase { suspend operator fun invoke(cardId: CardId, title: String, url: String): Boolean }
interface EditCardLinkUseCase { suspend operator fun invoke(id: CardLinkId, title: String, url: String): Boolean }
interface DeleteCardLinkUseCase { suspend operator fun invoke(id: CardLinkId): Boolean }

interface CreateAndAssignLabelUseCase { suspend operator fun invoke(cardId: CardId, name: String): Boolean }
interface SetLabelAssignedUseCase { suspend operator fun invoke(cardId: CardId, labelId: LabelId, assigned: Boolean): Boolean }

interface AddChecklistItemUseCase { suspend operator fun invoke(cardId: CardId, title: String): Boolean }
interface RenameChecklistItemUseCase { suspend operator fun invoke(id: ChecklistItemId, title: String): Boolean }
interface SetChecklistItemDoneUseCase { suspend operator fun invoke(id: ChecklistItemId, isDone: Boolean): Boolean }
interface DeleteChecklistItemUseCase { suspend operator fun invoke(id: ChecklistItemId): Boolean }

interface SetCardTitleUseCase {
    suspend operator fun invoke(cardId: CardId, title: String): Boolean
}

interface SetCardDescriptionUseCase {
    suspend operator fun invoke(cardId: CardId, description: String): Boolean
}

interface SetCardDeadlineUseCase {
    suspend operator fun invoke(cardId: CardId, deadline: LocalDate?): Boolean
}

interface DeleteCardUseCase { suspend operator fun invoke(cardId: CardId): Boolean }

interface SetCardDoneUseCase {
    suspend operator fun invoke(cardId: CardId, isDone: Boolean): Boolean

    suspend fun withUndo(cardId: CardId, isDone: Boolean): CardChange? =
        if (invoke(cardId, isDone)) CardChange() else null
}

fun interface ObserveArchivedWeeksUseCase {
    operator fun invoke(projectId: ProjectId): Flow<List<app.assister.domain.api.model.week.ArchivedWeek>>
}

fun interface ObserveArchivedWeekCardsUseCase {
    operator fun invoke(projectId: ProjectId, weekStart: LocalDate): Flow<List<app.assister.domain.api.model.week.ArchivedWeekCard>>
}

/** Текущая плановая неделя в часовом поясе аккаунта. */
interface GetCurrentWeekUseCase {
    operator fun invoke(): WeekPeriod
}

/** Текущий обработанный период и оставшееся до его закрытия время. */
fun interface ObserveCurrentWeekUseCase {
    operator fun invoke(): Flow<app.assister.domain.api.model.CurrentWeekState>
}

/** Период открытой доски обновляется после записи закрытой недели. */
fun interface ObserveBoardWeekUseCase {
    operator fun invoke(): Flow<WeekPeriod>
}

fun interface ObservePendingWeekSummaryUseCase {
    operator fun invoke(): Flow<PendingWeekSummary?>
}

fun interface DismissWeekSummaryUseCase {
    suspend operator fun invoke(weekStart: LocalDate)
}

/** Закрывает неделю, начинающуюся в понедельник [weekStart], если её граница уже наступила. */
interface CloseWeekUseCase {
    suspend operator fun invoke(weekStart: LocalDate): CloseWeekResult
}

/**
 * Закрывает по порядку все недели, граница которых прошла после последней закрытой.
 * Первый запуск только запоминает текущую неделю. Возвращает недели, закрытые этим вызовом.
 */
interface CatchUpWeeksUseCase {
    suspend operator fun invoke(): List<CloseWeekResult.Closed>
}

/** Возвращает архивную карточку открытой в текущую неделю её проекта. */
fun interface ReturnArchivedCardUseCase {
    suspend operator fun invoke(cardId: CardId): app.assister.domain.api.model.week.ReturnArchivedCardResult
}

/** Загружает сохранённый пояс аккаунта при запуске; если его нет, сохраняет пояс устройства. */
fun interface LoadAccountTimeZoneUseCase {
    suspend operator fun invoke(): app.assister.core.time.AccountTimeZoneSettings
}

/** Текущий пояс аккаунта и запланированная смена — для первого запуска и настроек. */
fun interface ObserveAccountTimeZoneUseCase {
    operator fun invoke(): Flow<app.assister.core.time.AccountTimeZoneSettings>
}

/**
 * Планирует смену пояса аккаунта с ближайшей границы недели. Повторный вызов заменяет запланированную смену,
 * выбор действующего пояса отменяет её.
 */
fun interface ScheduleAccountTimeZoneChangeUseCase {
    suspend operator fun invoke(zone: kotlinx.datetime.TimeZone): app.assister.core.time.AccountTimeZoneSettings
}

/** Карточки текущей недели по всем активным проектам: группы в порядке боковой панели, строки — в порядке доски. */
fun interface ObserveMyWeekUseCase {
    operator fun invoke(): Flow<List<app.assister.domain.api.model.MyWeekGroup>>
}

/** Прогноз закрытия текущей недели для «Моей недели»; пересчитывается при изменении доски и недели. */
fun interface ObserveWeekForecastUseCase {
    operator fun invoke(): Flow<app.assister.domain.api.model.week.WeekForecast>
}

/** Добавляет карточку во «Входящие» вручную или голосом; `null` для пустого заголовка. */
fun interface AddInboxCardUseCase {
    suspend operator fun invoke(title: String, source: app.assister.domain.api.model.CardSource): CardId?
}

/** Карточки «Входящих» вне архива: открытые и выполненные, в порядке добавления. */
fun interface ObserveInboxUseCase {
    operator fun invoke(): Flow<List<app.assister.domain.api.model.InboxCard>>
}

/** Архив входящих: новые недели сверху. */
fun interface ObserveInboxArchiveUseCase {
    operator fun invoke(): Flow<List<app.assister.domain.api.model.InboxCard>>
}

fun interface ObserveInboxColumnsUseCase {
    operator fun invoke(projectId: ProjectId): Flow<List<InboxColumn>>
}

fun interface SetInboxCardDeadlineUseCase {
    suspend operator fun invoke(cardId: CardId, deadline: LocalDate?): Boolean
}

fun interface MoveInboxCardUseCase {
    suspend operator fun invoke(cardId: CardId, projectId: ProjectId, columnId: ColumnId, deadline: InboxDeadlineChange): Long?
}

fun interface ObserveInboxArchivedWeeksUseCase {
    operator fun invoke(): Flow<List<app.assister.domain.api.model.week.ArchivedWeek>>
}
fun interface ObserveInboxArchivedWeekCardsUseCase {
    operator fun invoke(weekStart: LocalDate): Flow<List<app.assister.domain.api.model.week.ArchivedWeekCard>>
}

/** Поиск проектов и карточек: активное, архив по явному выбору и область одного проекта (S02, S03). */
fun interface SearchUseCase {
    suspend operator fun invoke(query: app.assister.domain.api.model.SearchQuery): app.assister.domain.api.model.SearchResult
}
