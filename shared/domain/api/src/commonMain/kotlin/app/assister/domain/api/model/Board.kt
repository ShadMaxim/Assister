package app.assister.domain.api.model

import kotlin.jvm.JvmInline
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

@JvmInline
value class ProjectId(val value: String)

@JvmInline
value class CardCommentId(val value: String)

@JvmInline
value class CardLinkId(val value: String)

@JvmInline
value class LabelId(val value: String)

@JvmInline
value class ChecklistItemId(val value: String)

@JvmInline
value class ColumnId(val value: String)

@JvmInline
value class CardId(val value: String)

enum class ProjectColor { Green, Blue, Yellow, Pink, Violet, Teal }

data class Project(
    val id: ProjectId,
    val name: String,
    val color: ProjectColor = ProjectColor.Green,
    val isPinned: Boolean = false,
    val archivedAt: Instant? = null,
)

/**
 * Назначение колонки. От него зависит закрытие недели, поэтому логика опирается
 * на [kind], а не на название колонки.
 */
enum class ColumnKind {
    CurrentWeek,
    NextWeek,
    Later,
    Custom,
}

data class Card(
    val id: CardId,
    val title: String,
    val isDone: Boolean,
    val deadline: LocalDate? = null,
    val description: String = "",
    val checklist: List<ChecklistItem> = emptyList(),
    val labelIds: List<LabelId> = emptyList(),
    val links: List<CardLink> = emptyList(),
    val comments: List<CardComment> = emptyList(),
    val history: List<CardHistoryEvent> = emptyList(),
    /** Сколько раз карточка переносилась на следующую неделю. */
    val carryCount: Int = 0,
    val deadlineTime: kotlinx.datetime.LocalTime? = null,
)

/** Событие хронологии карточки из журнала операций. [isSystem] — событие закрытия недели, иначе действие пользователя. */
data class CardHistoryEvent(
    val id: String,
    val at: Instant,
    val kind: CardHistoryKind,
    val isSystem: Boolean = false,
    val columnTitle: String? = null,
    val weekStart: LocalDate? = null,
    val carryCount: Int? = null,
    val change: CardFieldChange? = null,
)

data class CardFieldChange(val field: String, val previous: String?, val current: String?, val item: String?)

enum class CardHistoryKind { Created, Done, Reopened, Moved, Carried, Raised, Archived, Returned, Restored, Changed }

data class CardComment(val id: CardCommentId, val text: String, val authorId: String, val createdAt: Instant)

data class CardLink(val id: CardLinkId, val title: String, val url: String)

data class ChecklistItem(val id: ChecklistItemId, val title: String, val isDone: Boolean)

data class BoardColumn(
    val id: ColumnId,
    val title: String,
    val kind: ColumnKind,
    val cards: List<Card>,
)

data class Label(val id: LabelId, val name: String)

data class Board(
    val project: Project,
    val columns: List<BoardColumn>,
    val labels: List<Label> = emptyList(),
)
