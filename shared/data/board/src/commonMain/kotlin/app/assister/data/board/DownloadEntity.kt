package app.assister.data.board

import app.assister.core.database.entity.EntityType
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

internal enum class DownloadEntity(val wireName: String) {
    WORKSPACE("workspace"),
    PROJECT(EntityType.PROJECT),
    COLUMN(EntityType.COLUMN),
    CARD(EntityType.CARD),
    CHECKLIST_ITEM(EntityType.CHECKLIST_ITEM),
    LABEL(EntityType.LABEL),
    CARD_LABEL(EntityType.CARD_LABEL),
    CARD_LINK(EntityType.CARD_LINK),
    COMMENT("comment"),
    CLOSED_WEEK("closed_week");

    companion object {
        fun fromWire(name: String): DownloadEntity = requireNotNull(entries.firstOrNull { it.wireName == name })
    }
}

@OptIn(ExperimentalSerializationApi::class)
internal val downloadJson = Json {
    namingStrategy = JsonNamingStrategy.SnakeCase
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun JsonObject.objectAt(key: String): JsonObject = requireNotNull(this[key] as? JsonObject)
internal fun JsonObject.arrayAt(key: String): JsonArray = requireNotNull(this[key] as? JsonArray)

internal fun JsonObject.optionalText(key: String): String? = primitiveOrNull(key)?.let {
    require(it.isString)
    it.content
}

internal fun JsonObject.text(key: String): String = requireNotNull(optionalText(key))

internal fun JsonObject.optionalLong(key: String): Long? = primitiveOrNull(key)?.let {
    require(!it.isString)
    requireNotNull(it.longOrNull)
}

internal fun JsonObject.number(key: String): Long = requireNotNull(optionalLong(key))

internal fun JsonObject.flag(key: String): Boolean {
    val value = requireNotNull(primitiveOrNull(key))
    require(!value.isString)
    return requireNotNull(value.booleanOrNull)
}

private fun JsonObject.primitiveOrNull(key: String): JsonPrimitive? {
    val value = requireNotNull(this[key])
    return if (value == JsonNull) null else requireNotNull(value as? JsonPrimitive)
}
