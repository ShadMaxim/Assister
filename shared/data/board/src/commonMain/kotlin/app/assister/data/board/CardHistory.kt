package app.assister.data.board

import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import app.assister.domain.api.model.CardHistoryEvent
import app.assister.domain.api.model.CardHistoryKind
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/**
 * Собирает хронологию карточек из журнала. Операции одной транзакции имеют одно время и склеиваются в одно событие;
 * время закрытия недели определяется по операции `week create`. Если операции создания нет (данные прототипа),
 * событие «Создана» берётся из [createdAt] карточки.
 */
internal object CardHistory {
    fun build(
        operations: List<OperationEntity>,
        columnTitles: Map<String, String>,
        createdAt: Map<String, Long>,
    ): Map<String, List<CardHistoryEvent>> {
        val closings = operations.filter { it.entityType == EntityType.WEEK && it.action == OperationAction.CREATE }.map { it.createdAt }.toSet()
        val byCard = operations.filter { it.entityType == EntityType.CARD }.groupBy { it.entityId }
        return createdAt.mapValues { (cardId, created) ->
            val events = byCard[cardId].orEmpty().groupBy { it.createdAt }.flatMap { (at, group) -> events(group, at, at in closings, columnTitles) }
            val withCreation = if (events.any { it.kind == CardHistoryKind.Created }) events
            else listOf(CardHistoryEvent("$cardId:created", Instant.fromEpochMilliseconds(created), CardHistoryKind.Created)) + events
            withCreation.sortedWith(compareBy({ it.at }, { it.kind != CardHistoryKind.Created }))
        }
    }

    private fun events(group: List<OperationEntity>, at: Long, isClosing: Boolean, columnTitles: Map<String, String>): List<CardHistoryEvent> {
        val time = Instant.fromEpochMilliseconds(at)
        val id = group.first().id
        fun set(field: String) = group.lastOrNull { it.action == OperationAction.SET && it.field == field }
        fun event(kind: CardHistoryKind, suffix: String, system: Boolean = isClosing, column: String? = null, week: LocalDate? = null, carry: Int? = null) =
            CardHistoryEvent("$id:$suffix", time, kind, system, column, week, carry)
        return buildList {
            val created = group.any { it.action == OperationAction.CREATE }
            // Возврат из архива сам переводит карточку в текущую неделю открытой: отдельные «Снова в работе» и «Перемещена» не нужны.
            if (set("archived_week_start")?.let { it.value == null } == true) {
                add(event(CardHistoryKind.Returned, "return", system = false))
                return@buildList
            }
            if (created) add(event(CardHistoryKind.Created, "create", system = false))
            set("deleted_at")?.takeIf { it.value == null }?.let { add(event(CardHistoryKind.Restored, "restore", system = false)) }
            set("is_done")?.let { add(event(if (it.value == "true") CardHistoryKind.Done else CardHistoryKind.Reopened, "done", system = false)) }
            if (!created) set("column_id")?.let {
                val title = it.value?.let(columnTitles::get)
                add(event(if (isClosing) CardHistoryKind.Raised else CardHistoryKind.Moved, "column", column = title))
            }
            // Догон нескольких недель пишет операции с одним временем: итоговый счётчик — наибольший.
            group.filter { it.action == OperationAction.SET && it.field == "carry_count" }.mapNotNull { it.value?.toIntOrNull() }.maxOrNull()
                ?.let { add(event(CardHistoryKind.Carried, "carry", system = true, carry = it)) }
            set("archived_week_start")?.let {
                val week = it.value
                if (week != null) add(event(CardHistoryKind.Archived, "archive", system = true, week = LocalDate.parse(week)))
            }
        }
    }
}
