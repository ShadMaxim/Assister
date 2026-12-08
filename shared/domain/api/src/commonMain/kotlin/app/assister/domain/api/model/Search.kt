package app.assister.domain.api.model

import kotlinx.datetime.LocalDate

/**
 * Запрос поиска (S03). Обычный поиск скрывает архив и сообщает число скрытых совпадений;
 * [includeActive] и [includeArchive] независимо выбирают области; [projectId] ограничивает поиск одним проектом.
 */
data class SearchQuery(
    val text: String,
    val includeArchive: Boolean = false,
    val projectId: ProjectId? = null,
    val includeActive: Boolean = true,
)

data class SearchMoveTarget(val columnId: ColumnId, val title: String)

data class SearchResult(
    val hits: List<SearchHit>,
    /** Архивные совпадения, не показанные без [SearchQuery.includeArchive]. */
    val hiddenArchived: Int = 0,
    /** Первое из скрытых совпадений — для подсказки «В архиве ещё N совпадений — …». */
    val firstHidden: SearchHit? = null,
)

/** Экран, который открывает результат поиска. */
sealed interface SearchTarget {
    /** Доска проекта; [cardId] — карточка для открытия. */
    data class Board(val projectId: ProjectId, val cardId: CardId? = null) : SearchTarget
    /** Архив закрытой недели проекта с выбранной карточкой. */
    data class WeekArchive(val projectId: ProjectId, val projectName: String, val weekStart: LocalDate, val cardId: CardId) : SearchTarget
    data class Inbox(val cardId: CardId) : SearchTarget
    data class InboxArchive(val weekStart: LocalDate, val cardId: CardId) : SearchTarget
    /** Список архивных проектов: архивный проект и карточки его доски. */
    data class ArchivedProjects(val projectId: ProjectId) : SearchTarget
}

/**
 * Найденный проект или карточка. Удалённое в выдачу не попадает.
 * [matchRank]: 0 — точное название, 1 — начало названия, 2 — остальное.
 */
sealed interface SearchHit {
    val title: String
    val isArchived: Boolean
    val matchRank: Int
    val target: SearchTarget
    /** Позиции подсветки в исходном заголовке. */
    val titleMatches: List<IntRange>

    data class ProjectHit(
        val projectId: ProjectId,
        override val title: String,
        val color: ProjectColor,
        override val isArchived: Boolean,
        override val matchRank: Int,
        override val target: SearchTarget,
        override val titleMatches: List<IntRange> = emptyList(),
    ) : SearchHit

    data class CardHit(
        val cardId: CardId,
        override val title: String,
        /** Проект карточки; `null` — карточка во «Входящих». */
        val projectId: ProjectId?,
        val projectName: String?,
        val isDone: Boolean,
        /** Понедельник недели архива; `null` — карточка не в архиве недель. */
        val archivedWeekStart: LocalDate?,
        /** Карточка в архиве недели или в архивном проекте. */
        override val isArchived: Boolean,
        override val matchRank: Int,
        override val target: SearchTarget,
        /** Номер недели архива (W44); заполняет use case. */
        val archivedWeekNumber: Int? = null,
        override val titleMatches: List<IntRange> = emptyList(),
        val projectColor: ProjectColor? = null,
        val columnTitle: String? = null,
        val deadline: LocalDate? = null,
        val checklistTotal: Int = 0,
        val checklistDone: Int = 0,
        val nextColumn: SearchMoveTarget? = null,
        val deadlineTime: kotlinx.datetime.LocalTime? = null,
    ) : SearchHit
}
