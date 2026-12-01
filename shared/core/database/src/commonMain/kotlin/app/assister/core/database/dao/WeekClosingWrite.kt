package app.assister.core.database.dao

import app.assister.core.database.entity.WeekSummaryCardEntity
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ClosedWeekEntity
import app.assister.core.database.entity.ClosedWeekProjectEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.ProjectEntity

/** Доска аккаунта перед границей: неудалённые проекты, их колонки и карточки вне архива, включая удалённые. */
class WeekClosingSnapshot(
    val projects: List<ProjectEntity>,
    val columns: List<ColumnEntity>,
    val cards: List<CardEntity>,
    /** Последний ключ сортировки в колонке среди всех её карточек, включая архивные и удалённые. */
    val lastSortKeys: Map<String, String>,
    /** Карточки «Входящих» без архива. */
    val inbox: List<CardEntity> = emptyList(),
)

/** Новые значения полей карточки после закрытия. */
data class CardClosingUpdate(
    val cardId: String,
    /** `null` — карточка «Входящих». */
    val columnId: String?,
    val sortKey: String,
    val carryCount: Int,
    val archivedWeekStart: String?,
    val archivedSortKey: String? = null,
)

/** Всё, что закрытие недели записывает одной транзакцией. */
class WeekClosingWrite(
    val cards: List<CardClosingUpdate>,
    val operations: List<OperationEntity>,
    val week: ClosedWeekEntity,
    val projects: List<ClosedWeekProjectEntity>,
    val summaryCards: List<WeekSummaryCardEntity>,
)
