package app.assister.data.board

import app.assister.core.database.dao.ProfileExportData
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.DateTimeComponents
import kotlinx.datetime.offsetAt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Формат выгрузки профиля. Версию меняют при любом несовместимом изменении структуры. */
const val PROFILE_EXPORT_FORMAT_VERSION = 1

// Новые ключи meta не должны автоматически попадать в пользовательскую выгрузку.
private val exportedSettings = setOf(
    "settings.board.hide_completed",
    "settings.weekly.target",
    "settings.speech.context_enabled",
)

private val prettyJson = Json { prettyPrint = true; prettyPrintIndent = "  " }

/**
 * Собирает JSON версии 1 из снимка базы без служебных таблиц и удалённых записей. Структура вложенная:
 * проекты → колонки → карточки; карточки без колонки лежат в `inbox`. Время — ISO 8601 со смещением пояса аккаунта,
 * дедлайны и даты недель остаются датами. Кириллица пишется как есть.
 */
internal fun buildProfileJson(data: ProfileExportData, exportedAt: Instant, appVersion: String): String {
    val zone = data.meta.firstOrNull { it.key == ZONE_KEY }?.value?.let { runCatching { TimeZone.of(it) }.getOrNull() }
        ?: TimeZone.UTC
    fun time(ms: Long?): JsonElement = ms?.let { JsonPrimitive(formatTime(Instant.fromEpochMilliseconds(it), zone)) } ?: JsonNull
    fun str(value: String?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull

    val labelsById = data.labels.associateBy { it.id }
    val checklist = data.checklistItems.groupBy { it.cardId }
    val links = data.links.groupBy { it.cardId }
    val comments = data.comments.groupBy { it.cardId }
    val labelIds = data.cardLabels.filter { it.labelId in labelsById }.groupBy { it.cardId }

    fun card(c: app.assister.core.database.entity.CardEntity) = buildJsonObject {
        put("id", c.id); put("title", c.title); put("description", c.description)
        put("isDone", c.isDone); put("doneAt", time(c.doneAt)); put("deadline", str(c.deadline))
        if (c.deadlineTime != null) put("deadlineTime", c.deadlineTime)
        put("carryCount", c.carryCount); put("archivedWeekStart", str(c.archivedWeekStart))
        put("source", c.source); put("createdAt", time(c.createdAt)); put("updatedAt", time(c.updatedAt))
        put("labelIds", buildJsonArray { labelIds[c.id].orEmpty().forEach { add(JsonPrimitive(it.labelId)) } })
        put("checklist", buildJsonArray {
            checklist[c.id].orEmpty().forEach {
                add(buildJsonObject { put("id", it.id); put("title", it.title); put("isDone", it.isDone); put("createdAt", time(it.createdAt)); put("updatedAt", time(it.updatedAt)) })
            }
        })
        put("links", buildJsonArray {
            links[c.id].orEmpty().forEach {
                add(buildJsonObject { put("id", it.id); put("title", it.title); put("url", it.url); put("createdAt", time(it.createdAt)); put("updatedAt", time(it.updatedAt)) })
            }
        })
        put("comments", buildJsonArray {
            comments[c.id].orEmpty().forEach {
                add(buildJsonObject { put("id", it.id); put("text", it.text); put("authorId", it.authorId); put("createdAt", time(it.createdAt)); put("updatedAt", time(it.updatedAt)) })
            }
        })
    }

    val cardsByColumn = data.cards.filter { it.columnId != null }.groupBy { it.columnId }
    val columnsByProject = data.columns.groupBy { it.projectId }
    val weekProjects = data.weekProjects.groupBy { it.weekStart }
    val weekCards = data.weekCards.groupBy { it.weekStart }

    val root = buildJsonObject {
        put("formatVersion", PROFILE_EXPORT_FORMAT_VERSION)
        put("exportedAt", formatTime(exportedAt, zone))
        put("appVersion", appVersion)
        put("accountTimeZone", zone.id)
        put("settings", buildJsonObject {
            data.meta.filter { it.key in exportedSettings }.forEach {
                val value = it.value
                put(it.key.removePrefix("settings."), if (value == "true" || value == "false") JsonPrimitive(value.toBoolean()) else JsonPrimitive(value))
            }
        })
        put("labels", buildJsonArray {
            data.labels.forEach { add(buildJsonObject { put("id", it.id); put("name", it.name) }) }
        })
        put("projects", buildJsonArray {
            data.projects.forEach { p ->
                add(buildJsonObject {
                    put("id", p.id); put("name", p.name); put("color", p.color); put("isPinned", p.isPinned)
                    put("createdAt", time(p.createdAt)); put("updatedAt", time(p.updatedAt)); put("archivedAt", time(p.archivedAt))
                    put("columns", buildJsonArray {
                        columnsByProject[p.id].orEmpty().forEach { c ->
                            add(buildJsonObject {
                                put("id", c.id); put("title", c.title); put("kind", c.kind)
                                put("createdAt", time(c.createdAt)); put("updatedAt", time(c.updatedAt))
                                put("cards", buildJsonArray { cardsByColumn[c.id].orEmpty().forEach { add(card(it)) } })
                            })
                        }
                    })
                })
            }
        })
        put("inbox", buildJsonArray { data.cards.filter { it.columnId == null }.forEach { add(card(it)) } })
        put("weeks", buildJsonArray {
            data.weeks.forEach { w ->
                add(buildJsonObject {
                    put("weekStart", w.weekStart); put("closedAt", time(w.closedAt))
                    put("archivedCount", w.archivedCount); put("carriedCount", w.carriedCount)
                    put("raisedCount", w.raisedCount); put("inboxArchived", w.inboxArchived)
                    put("mostCarried", runCatching { Json.parseToJsonElement(w.mostCarried) }.getOrNull() as? JsonArray ?: JsonArray(emptyList()))
                    put("projects", buildJsonArray {
                        weekProjects[w.weekStart].orEmpty().forEach {
                            add(buildJsonObject { put("projectId", it.projectId); put("archived", it.archived); put("carried", it.carried); put("raised", it.raised) })
                        }
                    })
                    put("cards", buildJsonArray {
                        weekCards[w.weekStart].orEmpty().forEach {
                            add(buildJsonObject { put("cardId", it.cardId); put("title", it.title); put("projectName", it.projectName); put("carryCount", it.carryCount); put("position", it.position) })
                        }
                    })
                })
            }
        })
    }
    return prettyJson.encodeToString(JsonObject.serializer(), root) + "\n"
}

private const val ZONE_KEY = "account_time_zone"

private fun formatTime(instant: Instant, zone: TimeZone): String =
    instant.format(DateTimeComponents.Formats.ISO_DATE_TIME_OFFSET, zone.offsetAt(instant))
