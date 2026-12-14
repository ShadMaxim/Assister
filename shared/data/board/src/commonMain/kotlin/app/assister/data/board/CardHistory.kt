package app.assister.data.board

import app.assister.core.database.entity.EntityType
import app.assister.core.database.entity.OperationAction
import app.assister.core.database.entity.OperationEntity
import app.assister.domain.api.model.CardHistoryEvent
import app.assister.domain.api.model.CardHistoryKind
import app.assister.domain.api.model.CardFieldChange
import kotlin.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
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
            val (accepted, local) = byCard[cardId].orEmpty().partition { it.field == "server_history" }
            val confirmed = accepted.map { it.id.substringAfter(':').substringBefore(':') }.toSet()
            val events = local.filterNot { it.id in confirmed && it.action == OperationAction.SET }
                .groupBy { it.createdAt }.flatMap { (at, group) -> events(group, at, at in closings, columnTitles) } +
                accepted.sortedBy { it.id.substringAfterLast(':').toLong() }.flatMap { changes(it, columnTitles) }
            val withCreation = if (events.any { it.kind == CardHistoryKind.Created }) events
            else listOf(CardHistoryEvent("$cardId:created", Instant.fromEpochMilliseconds(created), CardHistoryKind.Created)) + events
            withCreation.sortedWith(compareBy({ it.at }, { it.kind != CardHistoryKind.Created }))
        }
    }

    private fun changes(row: OperationEntity, columns: Map<String, String>): List<CardHistoryEvent> {
        val data = downloadJson.decodeFromString<JsonObject>(requireNotNull(row.value))
        val closing = data["closing"] as? JsonObject
        if (closing != null) {
            val kind = when (closing.text("kind")) {
                "carry" -> CardHistoryKind.Carried
                "raise" -> CardHistoryKind.Raised
                "archive" -> CardHistoryKind.Archived
                else -> error("Unknown closing action")
            }
            return listOf(CardHistoryEvent(
                id = row.id,
                at = Instant.fromEpochMilliseconds(row.createdAt),
                kind = kind,
                isSystem = true,
                columnTitle = closing.optionalText("column")?.let(columns::get),
                weekStart = LocalDate.parse(closing.text("week")),
                carryCount = closing.number("count").toInt(),
            ))
        }
        val fields = data.objectAt("changes")
        val item = data.text("object").takeIf { data.text("kind") == "checklist_item" }
        return fields.keys.sorted().mapNotNull { field ->
            if (field == "sort_key" && "column_id" in fields) return@mapNotNull null
            val pair = fields.arrayAt(field)
            fun value(index: Int): String? {
                val raw = pair[index].jsonPrimitive.contentOrNull ?: return null
                return if (field == "column_id") columns[raw] ?: raw else raw
            }
            val accepted = if (field == "is_done" && item == null) {
                data["accepted_week"]?.jsonPrimitive?.contentOrNull?.let(LocalDate::parse)
            } else null
            CardHistoryEvent(
                id = "${row.id}:$field",
                at = Instant.fromEpochMilliseconds(if (accepted == null) row.createdAt else data.number("device_at")),
                weekStart = accepted,
                kind = CardHistoryKind.Changed,
                change = CardFieldChange(field, value(0), value(1), item),
            )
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
