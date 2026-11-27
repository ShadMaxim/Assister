package app.assister.domain.api.model

import kotlin.jvm.JvmInline

@JvmInline
value class ProjectId(val value: String)

@JvmInline
value class ColumnId(val value: String)

@JvmInline
value class CardId(val value: String)

data class Project(
    val id: ProjectId,
    val name: String,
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
)

data class BoardColumn(
    val id: ColumnId,
    val title: String,
    val kind: ColumnKind,
    val cards: List<Card>,
)

data class Board(
    val project: Project,
    val columns: List<BoardColumn>,
)
