package app.assister.data.board

import app.assister.core.database.dao.BoardDao
import app.assister.core.database.dao.SyncDownloadDao
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.CardLabelEntity
import app.assister.core.database.entity.LabelEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.core.database.entity.SyncDownloadRow
import app.assister.core.database.entity.ClosedWeekEntity
import app.assister.core.database.entity.ClosedWeekProjectEntity
import app.assister.core.database.entity.WeekSummaryCardEntity
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonObject

/** Materializes server rows in the normal Room tables and tracks the search rows to refresh. */
internal class DownloadProjection(
    private val dao: SyncDownloadDao,
    private val board: BoardDao,
    private val workspace: String,
    private val now: Long,
) {
    private val changedProjects = mutableSetOf<String>()
    private val changedCards = mutableSetOf<String>()

    suspend fun apply(row: SyncDownloadRow) {
        val preserve = dao.row(SyncDownloadRow.SERVER, row.entityType, row.entityId) == null
        when (DownloadEntity.fromWire(row.entityType)) {
            DownloadEntity.CLOSED_WEEK -> {
                require(!row.isDeleted)
                val data = downloadJson.decodeFromString<JsonObject>(requireNotNull(row.data))
                val week = kotlinx.datetime.LocalDate.parse(row.entityId).toString()
                require(data.text("week_start") == week)
                val projects = data.arrayAt("projects").map {
                    require(it is JsonObject && it.text("week_start") == week)
                    downloadJson.decodeFromJsonElement<ClosedWeekProjectEntity>(it)
                }
                val cards = data.arrayAt("cards").map {
                    require(it is JsonObject && it.text("week_start") == week)
                    downloadJson.decodeFromJsonElement<WeekSummaryCardEntity>(it)
                }
                board.confirmWeek(downloadJson.decodeFromJsonElement<ClosedWeekEntity>(data).copy(confirmed = true), projects, cards)
            }
            DownloadEntity.WORKSPACE -> {
                require(row.entityId == workspace && !row.isDeleted)
                val data = downloadJson.decodeFromString<JsonObject>(requireNotNull(row.data))
                setTimeZone(data.optionalText("time_zone"), data.optionalText("pending_time_zone"), data.optionalLong("pending_time_zone_from"))
            }
            DownloadEntity.PROJECT -> applyRow(row, preserve, dao::project, ::putProject) {
                it.copy(deletedAt = it.deletedAt ?: now)
            }
            DownloadEntity.COLUMN -> applyRow(row, preserve, dao::column, dao::put) {
                it.copy(deletedAt = it.deletedAt ?: now)
            }
            DownloadEntity.CARD -> applyRow(row, preserve, dao::card, ::putServerCard) {
                it.copy(deletedAt = it.deletedAt ?: now)
            }
            DownloadEntity.CHECKLIST_ITEM -> applyRow(row, preserve, dao::item, dao::put) {
                it.copy(deletedAt = it.deletedAt ?: now)
            }
            DownloadEntity.LABEL -> applyRow(row, preserve, dao::label, ::putServerLabel) {
                it.copy(deletedAt = it.deletedAt ?: now)
            }
            DownloadEntity.CARD_LABEL -> applyRow(row, preserve, dao::assignment, ::putServerAssignment) {
                it.copy(deletedAt = it.deletedAt ?: now)
            }
            DownloadEntity.CARD_LINK -> applyRow(row, preserve, dao::link, dao::put) {
                it.copy(deletedAt = it.deletedAt ?: now)
            }
            DownloadEntity.COMMENT -> applyRow(row, preserve, dao::comment, dao::put) {
                it.copy(deletedAt = it.deletedAt ?: now)
            }
        }
    }

    private suspend inline fun <reified T : Any> applyRow(
        row: SyncDownloadRow,
        preserve: Boolean,
        crossinline read: suspend (String) -> T?,
        crossinline write: suspend (T) -> Unit,
        crossinline deleted: (T) -> T,
    ) {
        val existing = if (row.data == null || preserve) read(row.entityId) else null
        if (preserve && existing != null) backup(DownloadEntity.fromWire(row.entityType), row.entityId, existing)
        val state = row.data?.let { downloadJson.decodeFromString<T>(it) } ?: existing ?: return
        write(if (row.isDeleted) deleted(state) else state)
    }

    suspend fun putProject(row: ProjectEntity) {
        dao.put(row)
        changedProjects.add(row.id)
    }

    suspend fun putCard(row: CardEntity) {
        dao.put(row)
        changedCards.add(row.id)
    }

    suspend fun deleteProject(row: ProjectEntity, at: Long) {
        putProject(row.copy(deletedAt = at, updatedAt = at))
        dao.deleteProjectCards(row.id, at)
        dao.deleteProjectColumns(row.id, at)
    }

    private suspend fun putServerCard(row: CardEntity) {
        val template = row.recurrenceId
        val week = row.recurrenceWeekStart
        if (template != null && week != null) {
            val existing = dao.recurringCard(template, week)
            if (existing != null && existing.id != row.id) {
                backup(DownloadEntity.CARD, existing.id, existing)
                dao.removeCard(existing.id)
                changedCards.add(existing.id)
            }
        }
        putCard(row)
    }

    private suspend fun putServerLabel(row: LabelEntity) {
        val existing = dao.labelByName(row.normalizedName)
        if (existing != null && existing.id != row.id) {
            backup(DownloadEntity.LABEL, existing.id, existing)
            dao.removeLabel(existing.id)
        }
        dao.put(row)
    }

    private suspend fun putServerAssignment(row: CardLabelEntity) {
        val existing = dao.assignmentByPair(row.cardId, row.labelId)
        if (existing != null && existing.id != row.id) {
            backup(DownloadEntity.CARD_LABEL, existing.id, existing)
            dao.removeAssignment(existing.id)
        }
        dao.put(row)
    }

    private suspend inline fun <reified T : Any> backup(type: DownloadEntity, id: String, data: T) {
        dao.saveLegacyRow(SyncDownloadRow(SyncDownloadRow.LEGACY, type.wireName, id, downloadJson.encodeToString(data), false, null))
    }

    suspend fun setTimeZone(current: String?, pending: String?, pendingFrom: Long?) {
        if (current != null) TimeZone.of(current)
        if (pending != null) TimeZone.of(pending)
        require((pending == null) == (pendingFrom == null))
        board.saveMetas(
            values = mapOf(
                "account_time_zone" to current,
                "account_time_zone_pending" to pending,
                "account_time_zone_pending_from" to pendingFrom?.toString(),
            ),
            operations = emptyList(),
        )
    }

    suspend fun refreshSearch() = board.refreshDownloadedSearchRows(changedProjects, changedCards)
}
