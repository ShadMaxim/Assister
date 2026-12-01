package app.assister.domain.impl.command

import app.assister.domain.api.command.CommandDraft
import app.assister.domain.api.command.CommandInputMode
import app.assister.domain.api.command.CommandParseResult
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class CommandCorpusTest {
    @Test
    fun parsesTextAndVoiceExamplesFromT08() {
        val file = File(requireNotNull(System.getProperty("assister.voiceCorpus")))
        val cases = Json.parseToJsonElement(file.readText()).jsonObject.getValue("cases").jsonArray
        val parse = DefaultParseCommandUseCase()

        for (element in cases) {
            val sample = element.jsonObject
            val expected = sample.getValue("expected").jsonObject
            val outcome = expected.string("outcome")
            if (outcome == "transcriptionOnly") continue

            val id = sample.string("id")
            val mode = if (sample.string("input") == "text") CommandInputMode.QuickAdd else CommandInputMode.Explicit
            val result = parse(sample.string("text"), mode)
            if (outcome == "noAction") {
                val failure = if (expected.string("reason") == "emptyInput") CommandParseResult.Empty else CommandParseResult.Unsupported
                assertEquals(failure, result, id)
                continue
            }
            val field = expected["field"]?.jsonPrimitive?.content
            val draft = if (field == "title" || field == "card") {
                assertIs<CommandParseResult.Incomplete>(result, id).draft
            } else {
                assertIs<CommandParseResult.Parsed>(result, id).draft
            }
            val action = expected["action"]?.jsonPrimitive?.content ?: when (expected.string("entity")) {
                "card" -> "setCardDone"
                else -> "addCard"
            }
            when (action) {
                "addCard" -> assertIs<CommandDraft.AddCard>(draft, id)
                "setCardDone" -> assertIs<CommandDraft.CompleteCard>(draft, id)
                "createColumn" -> assertIs<CommandDraft.CreateColumn>(draft, id)
                else -> error("Неизвестный тип команды $action в $id")
            }
            val title = expected["title"] ?: expected["draft"]?.jsonObject?.get("title")
            val titleAfterMatching = if (id == "speech-07") {
                assertEquals("Обновить Ktor в Бэкенде", draft.title, id)
                val possibleProject = requireNotNull(draft.possibleProject)
                assertEquals("Бэкенде", possibleProject.name, id)
                possibleProject.titleWithoutProject
            } else draft.title
            title?.let { assertEquals(it.jsonPrimitive.content, titleAfterMatching, id) }
        }
    }

    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
}
