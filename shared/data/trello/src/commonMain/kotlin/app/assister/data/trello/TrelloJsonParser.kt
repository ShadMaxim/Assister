package app.assister.data.trello

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Parsed, read-only view of a single Trello board export. No database IDs are generated here. */
data class TrelloBoardImport(
    val sourceId: String,
    val name: String,
    val closed: Boolean,
    val lists: List<TrelloListImport>,
    val cards: List<TrelloCardImport>,
    val sourceActionCount: Int,
    val ignoredActionCount: Int,
) {
    val availableCommentCount: Int get() = cards.sumOf { it.comments.size }
    val commentHistoryMayBeTruncated: Boolean get() = sourceActionCount >= TRELLO_BOARD_ACTION_EXPORT_LIMIT
}

const val TRELLO_BOARD_ACTION_EXPORT_LIMIT = 1_000

data class TrelloListImport(
    val sourceId: String,
    val name: String,
    val position: Double,
    val closed: Boolean,
)

data class TrelloCardImport(
    val sourceId: String,
    val name: String,
    val description: String,
    val sourceListId: String?,
    val position: Double,
    /** Trello's due completion flag is kept distinct from its archive/closed flag. */
    val dueComplete: Boolean,
    val closed: Boolean,
    val due: String?,
    val labels: List<TrelloLabelImport>,
    val checklists: List<TrelloChecklistImport>,
    val comments: List<TrelloCommentImport>,
)

data class TrelloLabelImport(val sourceId: String?, val name: String, val color: String?)

data class TrelloChecklistImport(
    val sourceId: String,
    val name: String,
    val items: List<TrelloChecklistItemImport>,
)

data class TrelloChecklistItemImport(
    val sourceId: String,
    val name: String,
    val complete: Boolean,
    val position: Double,
)

data class TrelloCommentImport(
    val sourceId: String,
    val text: String,
    val authorId: String,
    val createdAt: String,
)

data class TrelloImportDiagnostic(
    val code: Code,
    val path: String,
    val message: String,
    val severity: Severity = Severity.Warning,
) {
    enum class Severity { Warning, Error }
    enum class Code {
        InvalidJson,
        UnsupportedExport,
        MissingSection,
        InvalidRecord,
        DuplicateId,
        MissingReference,
        MissingPosition,
        UnsupportedData,
        LimitedHistory,
    }
}

data class TrelloParseResult(
    val board: TrelloBoardImport?,
    val diagnostics: List<TrelloImportDiagnostic>,
) {
    val isValid: Boolean get() = board != null
}

/** Tolerant parser for Trello's board JSON export. Unknown data is reported, never written. */
class TrelloJsonParser {
    fun parse(text: String): TrelloParseResult {
        val diagnostics = mutableListOf<TrelloImportDiagnostic>()
        val root = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
        if (root == null) {
            diagnostics += error(TrelloImportDiagnostic.Code.InvalidJson, "$", "Файл не является корректным JSON-объектом Trello.")
            return TrelloParseResult(null, diagnostics)
        }
        if (root["boards"] is JsonArray || root["id"].stringOrNull().isNullOrBlank() || root["name"].stringOrNull().isNullOrBlank()) {
            val reason = if (root["boards"] is JsonArray) "Экспорт Workspace пока не поддерживается; выберите JSON одной доски." else
                "В JSON не найдены обязательные поля доски id и name."
            diagnostics += error(TrelloImportDiagnostic.Code.UnsupportedExport, "$", reason)
            return TrelloParseResult(null, diagnostics)
        }

        val lists = root.readArray("lists", diagnostics, required = true).mapIndexedNotNull { index, element ->
            val path = "lists[$index]"
            val record = element.asObject(path, diagnostics) ?: return@mapIndexedNotNull null
            val id = record.requiredString("id", path, diagnostics) ?: return@mapIndexedNotNull null
            val name = record.requiredString("name", path, diagnostics) ?: return@mapIndexedNotNull null
            val position = record.readPosition(path, index, diagnostics)
            TrelloListImport(id, name, position, record["closed"].booleanOr(false))
        }.uniqueById("lists", diagnostics) { it.sourceId }
        val listsById = lists.associateBy { it.sourceId }

        val rawCards = root.readArray("cards", diagnostics, required = true).mapIndexedNotNull { index, element ->
            val path = "cards[$index]"
            val record = element.asObject(path, diagnostics) ?: return@mapIndexedNotNull null
            val id = record.requiredString("id", path, diagnostics) ?: return@mapIndexedNotNull null
            val name = record.requiredString("name", path, diagnostics) ?: return@mapIndexedNotNull null
            reportUnsupportedCardData(record, path, diagnostics)
            val labels = record.readArray("labels", diagnostics, path).mapIndexedNotNull { labelIndex, labelElement ->
                val labelPath = "$path.labels[$labelIndex]"
                val label = labelElement.asObject(labelPath, diagnostics) ?: return@mapIndexedNotNull null
                val labelName = label["name"].stringOrNull()
                if (labelName.isNullOrBlank()) {
                    diagnostics += warning(TrelloImportDiagnostic.Code.InvalidRecord, labelPath, "У метки отсутствует name; метка пропущена.")
                    null
                } else TrelloLabelImport(label["id"].stringOrNull(), labelName, label["color"].stringOrNull())
            }
            RawCard(
                sourceId = id,
                name = name,
                description = record["desc"].stringOrEmpty(),
                sourceListId = record["idList"].stringOrNull(),
                position = record.readPosition(path, index, diagnostics),
                dueComplete = record["dueComplete"].booleanOr(false),
                closed = record["closed"].booleanOr(false),
                due = record["due"].stringOrNull(),
                labels = labels,
            )
        }.uniqueById("cards", diagnostics) { it.sourceId }
        val cardsById = rawCards.associateBy { it.sourceId }

        val checklistsByCard = mutableMapOf<String, MutableList<TrelloChecklistImport>>()
        root.readArray("checklists", diagnostics).forEachIndexed { index, element ->
            val path = "checklists[$index]"
            val record = element.asObject(path, diagnostics) ?: return@forEachIndexed
            val id = record.requiredString("id", path, diagnostics) ?: return@forEachIndexed
            val cardId = record.requiredString("idCard", path, diagnostics) ?: return@forEachIndexed
            if (cardId !in cardsById) {
                diagnostics += warning(TrelloImportDiagnostic.Code.MissingReference, path, "Чек-лист ссылается на отсутствующую карточку $cardId и пропущен.")
                return@forEachIndexed
            }
            val name = record.requiredString("name", path, diagnostics) ?: return@forEachIndexed
            val items = record.readArray("checkItems", diagnostics, path).mapIndexedNotNull { itemIndex, itemElement ->
                val itemPath = "$path.checkItems[$itemIndex]"
                val item = itemElement.asObject(itemPath, diagnostics) ?: return@mapIndexedNotNull null
                val itemId = item.requiredString("id", itemPath, diagnostics) ?: return@mapIndexedNotNull null
                val itemName = item.requiredString("name", itemPath, diagnostics) ?: return@mapIndexedNotNull null
                val itemPosition = item.readPosition(itemPath, itemIndex, diagnostics)
                TrelloChecklistItemImport(itemId, itemName, item["state"].stringOrNull() == "complete", itemPosition)
            }.uniqueById(path, diagnostics) { it.sourceId }
            checklistsByCard.getOrPut(cardId, ::mutableListOf).add(TrelloChecklistImport(id, name, items))
        }

        val commentsByCard = mutableMapOf<String, MutableList<TrelloCommentImport>>()
        val actions = root.readArray("actions", diagnostics)
        var ignoredActionCount = 0
        actions.forEachIndexed { index, element ->
            val path = "actions[$index]"
            val action = element.asObject(path, diagnostics) ?: return@forEachIndexed
            if (action["type"].stringOrNull() != "commentCard") {
                ignoredActionCount++
                return@forEachIndexed
            }
            val data = action["data"] as? JsonObject
            val cardId = data?.get("card").asObjectOrNull()?.get("id").stringOrNull()
            val textValue = data?.get("text").stringOrNull()
            val actionId = action["id"].stringOrNull()
            val date = action["date"].stringOrNull()
            if (cardId == null || textValue == null || actionId == null || date == null) {
                diagnostics += warning(TrelloImportDiagnostic.Code.InvalidRecord, path, "Комментарий неполон и пропущен.")
                return@forEachIndexed
            }
            if (cardId !in cardsById) {
                diagnostics += warning(TrelloImportDiagnostic.Code.MissingReference, path, "Комментарий относится к отсутствующей карточке $cardId и пропущен.")
                return@forEachIndexed
            }
            commentsByCard.getOrPut(cardId, ::mutableListOf).add(
                TrelloCommentImport(actionId, textValue, action["idMemberCreator"].stringOrNull().orEmpty(), date),
            )
        }
        if (ignoredActionCount > 0) {
            diagnostics += warning(
                code = TrelloImportDiagnostic.Code.UnsupportedData,
                path = "actions",
                message = "История действий содержит $ignoredActionCount записей, которые не являются комментариями; она не импортируется.",
            )
        }
        if (actions.size >= TRELLO_BOARD_ACTION_EXPORT_LIMIT) {
            diagnostics += warning(
                code = TrelloImportDiagnostic.Code.LimitedHistory,
                path = "actions",
                message = "Экспорт содержит $TRELLO_BOARD_ACTION_EXPORT_LIMIT последних действий; более ранние комментарии могли не попасть в файл.",
            )
        }

        val cards = rawCards.map { card ->
            if (card.sourceListId != null && card.sourceListId !in listsById) {
                diagnostics += warning(TrelloImportDiagnostic.Code.MissingReference, "cards/${card.sourceId}/idList", "Карточка ссылается на отсутствующий список ${card.sourceListId}.")
            }
            TrelloCardImport(
                sourceId = card.sourceId,
                name = card.name,
                description = card.description,
                sourceListId = card.sourceListId,
                position = card.position,
                dueComplete = card.dueComplete,
                closed = card.closed,
                due = card.due,
                labels = card.labels,
                checklists = checklistsByCard[card.sourceId].orEmpty(),
                comments = commentsByCard[card.sourceId].orEmpty().sortedBy { it.createdAt },
            )
        }
        reportUnsupportedSections(root, diagnostics)
        return TrelloParseResult(
            board = TrelloBoardImport(
                sourceId = root.getValue("id").jsonPrimitive.content,
                name = root.getValue("name").jsonPrimitive.content,
                closed = root["closed"].booleanOr(false),
                lists = lists.sortedBy { it.position },
                cards = cards.sortedBy { it.position },
                sourceActionCount = actions.size,
                ignoredActionCount = ignoredActionCount,
            ),
            diagnostics = diagnostics,
        )
    }

    private fun reportUnsupportedSections(root: JsonObject, diagnostics: MutableList<TrelloImportDiagnostic>) {
        val unsupported = listOf("customFields", "pluginData", "members", "memberships", "checkItemStates")
            .filter { root[it]?.hasRecords() == true }
        if (unsupported.isNotEmpty()) {
            diagnostics += warning(
                code = TrelloImportDiagnostic.Code.UnsupportedData,
                path = "$",
                message = "Не импортируются разделы Trello: ${unsupported.joinToString()}.",
            )
        }
    }

    private fun reportUnsupportedCardData(
        card: JsonObject,
        path: String,
        diagnostics: MutableList<TrelloImportDiagnostic>,
    ) {
        val unsupported = listOf("attachments", "members", "idMembers", "customFieldItems", "checkItemStates", "stickers")
            .filter { card[it]?.hasRecords() == true }
        if (unsupported.isNotEmpty()) {
            diagnostics += warning(
                code = TrelloImportDiagnostic.Code.UnsupportedData,
                path = path,
                message = "У карточки есть неподдержанные данные, которые не будут перенесены: ${unsupported.joinToString()}.",
            )
        }
    }

    private fun JsonObject.readArray(
        key: String,
        diagnostics: MutableList<TrelloImportDiagnostic>,
        parentPath: String = "",
        required: Boolean = false,
    ): List<JsonElement> {
        val value = this[key]
        val path = if (parentPath.isEmpty()) key else "$parentPath.$key"
        if (value == null || value is kotlinx.serialization.json.JsonNull) {
            if (required) diagnostics += warning(TrelloImportDiagnostic.Code.MissingSection, path, "Обязательный раздел отсутствует; результат может быть неполным.")
            return emptyList()
        }
        if (value !is JsonArray) {
            diagnostics += warning(TrelloImportDiagnostic.Code.InvalidRecord, path, "Ожидался список записей; раздел пропущен.")
            return emptyList()
        }
        return value
    }

    private fun JsonElement?.asObject(path: String, diagnostics: MutableList<TrelloImportDiagnostic>): JsonObject? {
        val result = this as? JsonObject
        if (result == null) diagnostics += warning(TrelloImportDiagnostic.Code.InvalidRecord, path, "Запись должна быть JSON-объектом; она пропущена.")
        return result
    }

    private fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

    private fun JsonObject.requiredString(
        key: String,
        path: String,
        diagnostics: MutableList<TrelloImportDiagnostic>,
    ): String? = this[key].stringOrNull()?.takeIf { it.isNotBlank() } ?: run {
        diagnostics += warning(TrelloImportDiagnostic.Code.InvalidRecord, path, "У записи отсутствует обязательное поле $key; она пропущена.")
        null
    }

    private fun JsonObject.readPosition(
        path: String,
        fallback: Int,
        diagnostics: MutableList<TrelloImportDiagnostic>,
    ): Double = this["pos"].asDoubleOrNull() ?: run {
        diagnostics += warning(TrelloImportDiagnostic.Code.MissingPosition, path, "Позиция не задана; сохранён исходный порядок записей.")
        fallback.toDouble()
    }

    private fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonElement?.stringOrEmpty(): String = stringOrNull().orEmpty()
    private fun JsonElement?.booleanOr(default: Boolean): Boolean = (this as? JsonPrimitive)?.booleanOrNull ?: default
    private fun JsonElement?.asDoubleOrNull(): Double? = (this as? JsonPrimitive)?.doubleOrNull
    private fun JsonElement?.hasRecords(): Boolean = when (this) {
        is JsonArray -> isNotEmpty()
        is JsonObject -> isNotEmpty()
        else -> false
    }

    private fun <T> List<T>.uniqueById(
        path: String,
        diagnostics: MutableList<TrelloImportDiagnostic>,
        id: (T) -> String,
    ): List<T> {
        val seen = mutableSetOf<String>()
        return filter { value ->
            val key = id(value)
            if (seen.add(key)) true else {
                diagnostics += warning(TrelloImportDiagnostic.Code.DuplicateId, path, "Повторная запись с id $key пропущена.")
                false
            }
        }
    }

    private fun warning(code: TrelloImportDiagnostic.Code, path: String, message: String) =
        TrelloImportDiagnostic(code, path, message)

    private fun error(code: TrelloImportDiagnostic.Code, path: String, message: String) =
        TrelloImportDiagnostic(code, path, message, TrelloImportDiagnostic.Severity.Error)

    private data class RawCard(
        val sourceId: String,
        val name: String,
        val description: String,
        val sourceListId: String?,
        val position: Double,
        val dueComplete: Boolean,
        val closed: Boolean,
        val due: String?,
        val labels: List<TrelloLabelImport>,
    )
}
