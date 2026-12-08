package app.assister.domain.api.repository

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
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.week.CloseWeekResult
import app.assister.domain.api.model.week.PendingWeekSummary
import app.assister.domain.api.model.week.WeekClosingInput
import app.assister.domain.api.model.week.WeekClosingResult
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

/**
 * Хранилище проектов, колонок и карточек. Внедряется только в use case, не в компоненты и сторы.
 * Изменения сразу видны в потоках `observe*`.
 */
interface BoardRepository {
    fun observeLatestUndo(): Flow<UndoAction?>
    suspend fun undoAction(id: Long): UndoResult
    suspend fun addVoiceCard(columnId: ColumnId, title: String): CardId?

    fun observeProjects(): Flow<List<Project>>

    fun observeArchivedProjects(): Flow<List<Project>>

    fun observeArchivedWeeks(projectId: ProjectId): Flow<List<app.assister.domain.api.model.week.ArchivedWeek>>

    fun observeInboxArchivedWeeks(): Flow<List<app.assister.domain.api.model.week.ArchivedWeek>>
    fun observeInboxArchivedWeekCards(weekStart: LocalDate): Flow<List<app.assister.domain.api.model.week.ArchivedWeekCard>>
    suspend fun returnArchivedCard(cardId: CardId): app.assister.domain.api.model.week.ReturnArchivedCardResult
    fun observeArchivedWeekCards(projectId: ProjectId, weekStart: LocalDate): Flow<List<app.assister.domain.api.model.week.ArchivedWeekCard>>

    /** Доска проекта или `null`, если проекта нет. */
    fun observeBoard(projectId: ProjectId): Flow<Board?>

    /** Создаёт проект с системными колонками «Текущая неделя», «Следующая неделя» и «Позже». */
    suspend fun createProject(name: String, color: ProjectColor = ProjectColor.Green, isPinned: Boolean = false): ProjectId

    /** Удаляет только архивный проект; false означает, что проект недоступен для удаления. */
    suspend fun deleteArchivedProject(projectId: ProjectId): Boolean

    suspend fun archiveProject(projectId: ProjectId)

    suspend fun restoreProject(projectId: ProjectId)

    suspend fun setProjectColor(projectId: ProjectId, color: ProjectColor)

    suspend fun setProjectPinned(projectId: ProjectId, isPinned: Boolean)

    suspend fun moveCustomColumn(columnId: ColumnId, beforeColumnId: ColumnId?): Boolean

    suspend fun deleteCustomColumn(columnId: ColumnId): Boolean

    suspend fun renameColumn(columnId: ColumnId, title: String): Boolean

    suspend fun addColumn(projectId: ProjectId, title: String)

    /** Вставляет перед beforeCardId или в конец; false означает недоступную цель. */
    suspend fun moveCard(
        cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean = false,
    ): Boolean = moveCardWithUndo(cardId, targetColumnId, beforeCardId, requireNextColumn) != null

    suspend fun moveCardWithUndo(
        cardId: CardId, targetColumnId: ColumnId, beforeCardId: CardId?, requireNextColumn: Boolean,
    ): CardChange?

    suspend fun addCard(columnId: ColumnId, title: String)

    suspend fun setCardWeeklyRecurrence(cardId: CardId, enabled: Boolean): Boolean

    suspend fun materializeRecurringCards(weekStart: LocalDate): Int

    /** Создаёт карточку с дедлайном и отменой в одной транзакции. */
    suspend fun addCommandCard(columnId: ColumnId, title: String, deadline: LocalDate?, source: CardSource): app.assister.domain.api.command.CommandCardCreation?

    /** Создаёт карточку во «Входящих» с дедлайном и отменой в одной транзакции. */
    suspend fun addCommandInboxCard(title: String, deadline: LocalDate?, source: CardSource): app.assister.domain.api.command.CommandCardCreation?

    suspend fun addCommandCardWithTime(columnId: ColumnId, title: String, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?, source: CardSource): app.assister.domain.api.command.CommandCardCreation? =
        if (time == null) addCommandCard(columnId, title, deadline, source) else null

    suspend fun addCommandInboxCardWithTime(title: String, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?, source: CardSource): app.assister.domain.api.command.CommandCardCreation? =
        if (time == null) addCommandInboxCard(title, deadline, source) else null

    suspend fun addCardComment(cardId: CardId, text: String): Boolean

    suspend fun addCardLink(cardId: CardId, title: String, url: String): Boolean
    suspend fun editCardLink(id: CardLinkId, title: String, url: String): Boolean
    suspend fun deleteCardLink(id: CardLinkId): Boolean

    suspend fun createAndAssignLabel(cardId: CardId, name: String): Boolean
    suspend fun setLabelAssigned(cardId: CardId, labelId: LabelId, assigned: Boolean): Boolean

    suspend fun addChecklistItem(cardId: CardId, title: String): Boolean
    suspend fun renameChecklistItem(id: ChecklistItemId, title: String): Boolean
    suspend fun setChecklistItemDone(id: ChecklistItemId, isDone: Boolean): Boolean
    suspend fun deleteChecklistItem(id: ChecklistItemId): Boolean

    suspend fun setCardTitle(cardId: CardId, title: String): Boolean

    suspend fun setCardDescription(cardId: CardId, description: String): Boolean

    suspend fun setCardDeadline(cardId: CardId, deadline: LocalDate?): Boolean

    /** Атомарно обновляет дату и необязательное локальное время. */
    suspend fun setCardDeadlineWithTime(cardId: CardId, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?): Boolean =
        if (time == null) setCardDeadline(cardId, deadline) else false

    suspend fun deleteCard(cardId: CardId): Boolean

    suspend fun setCardDone(cardId: CardId, isDone: Boolean): Boolean = setCardDoneWithUndo(cardId, isDone) != null

    suspend fun setCardDoneWithUndo(cardId: CardId, isDone: Boolean): CardChange?

    /** Начало недели, на которую фактически переведены карточки. */
    fun observeActiveWeekStart(): Flow<LocalDate?>

    fun observePendingWeekSummary(): Flow<PendingWeekSummary?>

    suspend fun dismissWeekSummary(weekStart: LocalDate)

    suspend fun lastClosedWeek(): LocalDate?

    /** Добавляет карточку во «Входящие»; `null`, если заголовок пустой (I01). */
    suspend fun addInboxCard(title: String, source: app.assister.domain.api.model.CardSource): app.assister.domain.api.model.CardId?
    fun observeInbox(): Flow<List<app.assister.domain.api.model.InboxCard>>
    fun observeInboxArchive(): Flow<List<app.assister.domain.api.model.InboxCard>>
    fun observeInboxColumns(projectId: ProjectId): Flow<List<InboxColumn>>
    suspend fun setInboxCardDeadline(cardId: CardId, deadline: LocalDate?): Boolean
    suspend fun setInboxCardDeadlineWithTime(cardId: CardId, deadline: LocalDate?, time: kotlinx.datetime.LocalTime?): Boolean =
        if (time == null) setInboxCardDeadline(cardId, deadline) else false

    /** Переносит карточку в конец колонки; возвращает ID отмены или null для недоступной цели/карточки. */
    suspend fun moveInboxCard(cardId: CardId, projectId: ProjectId, columnId: ColumnId, deadline: InboxDeadlineChange): Long?

    /** Все живые проекты и карточки по словоформам запроса, включая архив, в порядке: точное название, начало названия, остальное (S02). */
    suspend fun search(query: String): List<app.assister.domain.api.model.SearchHit>

    /** Текущее состояние доски как вход расчёта закрытия недели [weekStart]; обновляется при изменениях (U03). */
    fun observeClosingInput(weekStart: LocalDate): Flow<app.assister.domain.api.model.week.WeekClosingInput>

    /** Карточки текущей недели всех активных проектов, сгруппированные по проекту (U01). */
    fun observeMyWeek(): Flow<List<app.assister.domain.api.model.MyWeekGroup>>

    /** Сохранённый пояс аккаунта; `null`, пока он не записан. */
    suspend fun accountTimeZone(): app.assister.core.time.AccountTimeZoneSettings?
    fun observeAccountTimeZone(): Flow<app.assister.core.time.AccountTimeZoneSettings?>
    /** Записывает [settings], только если пояс ещё не сохранён; возвращает сохранённое значение. */
    suspend fun initAccountTimeZone(settings: app.assister.core.time.AccountTimeZoneSettings): app.assister.core.time.AccountTimeZoneSettings
    suspend fun saveAccountTimeZone(settings: app.assister.core.time.AccountTimeZoneSettings)

    /** Неделя, с которой ведётся отсчёт границ; записывается один раз — возвращает сохранённое значение. */
    suspend fun weekTrackingStart(candidate: LocalDate): LocalDate

    /**
     * Закрывает неделю [weekStart] одной транзакцией: читает доску, применяет расчёт [close]
     * и записывает результат. Повторный вызов возвращает [CloseWeekResult.AlreadyClosed].
     */
    suspend fun closeWeek(weekStart: LocalDate, close: (WeekClosingInput) -> WeekClosingResult): CloseWeekResult
}
