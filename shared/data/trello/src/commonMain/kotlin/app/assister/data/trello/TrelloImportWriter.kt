package app.assister.data.trello

import androidx.room3.withWriteTransaction
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.ColumnKindValue
import app.assister.core.database.entity.MetaEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.data.board.SortKeys
import kotlin.time.Clock
import kotlin.time.Instant

sealed interface TrelloImportResult {
    data class Imported(val projectId: String, val cards: Int, val comments: Int, val checklistItems: Int) : TrelloImportResult
    data object AlreadyImported : TrelloImportResult
}

/** Записывает подтверждённый снимок Trello в Room. */
class TrelloImportWriter(
    private val database: AssisterDatabase,
    private val clock: Clock,
) {
    suspend fun write(snapshot: TrelloImportSnapshot): TrelloImportResult = database.withWriteTransaction transaction@{
        val boardDao = database.boardDao()
        val markerKey = "$MARKER_PREFIX${snapshot.sourceBoardId}"
        if (boardDao.meta(markerKey) != null) return@transaction TrelloImportResult.AlreadyImported

        val now = clock.now().toEpochMilliseconds()
        val project = ProjectEntity(
            id = snapshot.projectId,
            name = snapshot.projectName,
            sortKey = SortKeys.after(boardDao.lastProjectSortKey()),
            isPinned = false,
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )
        val columns = snapshot.columns.mapIndexed { index, column ->
            ColumnEntity(
                id = column.id,
                projectId = project.id,
                title = column.title,
                kind = if (index == 0) ColumnKindValue.CURRENT_WEEK else ColumnKindValue.CUSTOM,
                sortKey = SortKeys.sequence(snapshot.columns.size)[index],
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
        }
        val columnIds = snapshot.columns.associate { it.sourceId to it.id }
        val cards = snapshot.cards.mapIndexed { index, card ->
            CardEntity(
                id = card.id,
                columnId = card.targetColumnId?.let { targetId ->
                    snapshot.columns.firstOrNull { it.targetColumnId == targetId }?.id ?: targetId
                },
                title = card.title,
                description = card.description,
                sortKey = SortKeys.sequence(snapshot.cards.size)[index],
                isDone = card.isDone,
                doneAt = if (card.isDone) now else null,
                deadline = card.deadline?.take(10),
                carryCount = 0,
                archivedWeekStart = null,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
        }.map { card ->
            // Cards with an unmapped source list remain out of the board rather than
            // being attached to a foreign column. The planner normally prevents this.
            card.copy(columnId = card.columnId?.takeIf { id -> columns.any { it.id == id } })
        }

        boardDao.importSnapshot(projects = listOf(project), columns = columns, cards = cards, marker = MetaEntity(markerKey, now.toString()))

        var checklistItems = 0
        var comments = 0
        snapshot.cards.forEach { card ->
            card.checklists.forEach { checklist ->
                checklist.items.forEach { item ->
                    if (database.checklistDao().appendItem(item.sourceId, card.id, item.name, now) { SortKeys.after(null) }) {
                        checklistItems++
                    }
                }
            }
            card.comments.forEach { comment ->
                val createdAt = runCatching { Instant.parse(comment.createdAt).toEpochMilliseconds() }.getOrDefault(now)
                if (database.commentDao().add(app.assister.core.database.entity.CardCommentEntity(
                        id = comment.sourceId,
                        cardId = card.id,
                        text = comment.text,
                        authorId = comment.authorId.ifBlank { "trello" },
                        createdAt = createdAt,
                        updatedAt = createdAt,
                        deletedAt = null,
                    ))) comments++
            }
            card.labels.forEach { label -> database.labelDao().createAndAssign(card.id, label.name, now) }
        }
        TrelloImportResult.Imported(snapshot.projectId, cards.size, comments, checklistItems)
    }

    companion object {
        const val MARKER_PREFIX = "trello_import:"
    }
}
