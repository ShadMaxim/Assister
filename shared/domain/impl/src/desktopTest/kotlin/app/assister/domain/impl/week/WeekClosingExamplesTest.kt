package app.assister.domain.impl.week

import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.week.ClosedProject
import app.assister.domain.api.model.week.ClosingCard
import app.assister.domain.api.model.week.ClosingColumn
import app.assister.domain.api.model.week.ClosingProject
import app.assister.domain.api.model.week.ProjectClosingSummary
import app.assister.domain.api.model.week.WeekClosingInput
import app.assister.domain.api.model.week.WeekClosingResult
import app.assister.domain.api.model.week.WeekClosingSummary
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Прогоняет общие примеры `testdata/week-closing`, которые проходит и серверная реализация. */
class WeekClosingExamplesTest {

    @Test
    fun allSharedExamplesPass() {
        val dir = File(requireNotNull(System.getProperty("assister.weekClosingExamples")))
        val files = dir.listFiles { file -> file.extension == "json" }.orEmpty().sortedBy { it.name }
        assertTrue(files.size >= 8, "Найдено примеров: ${files.size}")
        files.forEach { file ->
            val json = Json.parseToJsonElement(file.readText()).jsonObject
            val input = json.obj("input")
            val weekStart = LocalDate.parse(input.string("weekStart"))
            val projects = input.list("projects").map(::project)
            val actual = WeekClosing.close(WeekClosingInput(weekStart, projects, input.list("inbox").map(::card)))
            // Назначение колонок не меняется, поэтому в ожидаемом результате берётся из входа.
            val kinds = projects.flatMap { it.columns }.associate { it.id to it.kind }
            assertEquals(expected(weekStart, json.obj("expected"), kinds), actual, file.name)
        }
    }

    private fun project(element: JsonElement) = element.jsonObject.let { json ->
        ClosingProject(
            ProjectId(json.string("id")),
            json.list("columns").map { column ->
                val value = column.jsonObject
                ClosingColumn(ColumnId(value.string("id")), kind(value.string("kind")), value.list("cards").map(::card))
            },
            isArchived = json["archived"]?.jsonPrimitive?.boolean ?: false,
        )
    }

    private fun expected(weekStart: LocalDate, json: JsonObject, kinds: Map<ColumnId, ColumnKind>): WeekClosingResult {
        val summary = json.obj("summary")
        return WeekClosingResult(
            weekStart = weekStart,
            projects = json.list("projects").map { element ->
                val project = element.jsonObject
                ClosedProject(
                    ProjectId(project.string("id")),
                    project.list("columns").map { column -> column.jsonObject.let { ClosingColumn(ColumnId(it.string("id")), kinds.getValue(ColumnId(it.string("id"))), it.list("cards").map(::card)) } },
                    project.list("archive").map(::card),
                )
            },
            inbox = json.list("inbox").map(::card),
            inboxArchive = json.list("inboxArchive").map(::card),
            summary = WeekClosingSummary(
                archived = summary.int("archived"),
                carried = summary.int("carried"),
                raised = summary.int("raised"),
                inboxArchived = summary.int("inboxArchived"),
                byProject = summary.list("byProject").map { element ->
                    element.jsonObject.let { ProjectClosingSummary(ProjectId(it.string("projectId")), it.int("archived"), it.int("carried"), it.int("raised")) }
                },
                mostCarried = summary.list("mostCarried").map { CardId(it.jsonPrimitive.content) },
            ),
        )
    }

    private fun kind(value: String) = when (value) {
        "current_week" -> ColumnKind.CurrentWeek
        "next_week" -> ColumnKind.NextWeek
        "later" -> ColumnKind.Later
        "custom" -> ColumnKind.Custom
        else -> error("Неизвестное назначение колонки: $value")
    }

    private fun card(element: JsonElement) = element.jsonObject.let { json ->
        ClosingCard(
            id = CardId(json.string("id")),
            isDone = json["done"]?.jsonPrimitive?.boolean ?: false,
            carryCount = json["carryCount"]?.jsonPrimitive?.int ?: 0,
            deadline = json["deadline"]?.jsonPrimitive?.content?.let(LocalDate::parse),
            isDeleted = json["deleted"]?.jsonPrimitive?.boolean ?: false,
        )
    }

    private fun JsonObject.obj(key: String) = getValue(key).jsonObject
    private fun JsonObject.list(key: String) = this[key]?.jsonArray.orEmpty()
    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
}
