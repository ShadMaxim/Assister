package app.assister.data.board

import app.assister.data.board.trello.TrelloImportDiagnostic
import app.assister.data.board.trello.TrelloJsonParser
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrelloJsonParserTest {
    private val parser = TrelloJsonParser()
    private val examples = Path.of(requireNotNull(System.getProperty("assister.trelloExamples")))

    private fun fixture(name: String) = Files.readString(examples.resolve(name))

    @Test
    fun parsesBoardListsCardsChecklistsLabelsAndChronologicalComments() {
        val result = parser.parse(fixture("full-board.json"))
        val board = assertNotNull(result.board)

        assertEquals("board-42", board.sourceId)
        assertEquals("Команда", board.name)
        assertFalse(board.closed)
        assertEquals(listOf("К выполнению", "Готово"), board.lists.map { it.name })
        assertEquals(listOf("card-report", "card-release", "card-archived"), board.cards.map { it.sourceId })

        val report = board.cards.first()
        assertEquals("Первая строка\nВторая строка", report.description)
        assertEquals("list-todo", report.sourceListId)
        assertEquals("2026-12-10T12:00:00.000Z", report.due)
        assertEquals("Важно", report.labels.single().name)
        assertEquals(listOf("Первый комментарий", "Второй комментарий"), report.comments.map { it.text })
        assertEquals(listOf("member-1", "member-2"), report.comments.map { it.authorId })

        val release = board.cards[1]
        assertTrue(release.dueComplete)
        assertFalse(release.closed)
        assertEquals(listOf("Перед выпуском"), release.checklists.map { it.name })
        assertEquals(listOf(true, false), release.checklists.single().items.map { it.complete })

        val archived = board.cards.last()
        assertTrue(archived.closed)
        assertFalse(archived.dueComplete)
        assertEquals(1, board.ignoredActionCount)
        assertEquals(3, board.sourceActionCount)
        assertEquals(2, board.availableCommentCount)
        assertFalse(board.commentHistoryMayBeTruncated)
        assertTrue(result.diagnostics.any { it.code == TrelloImportDiagnostic.Code.UnsupportedData && it.path == "actions" })
        assertTrue(result.diagnostics.any { it.code == TrelloImportDiagnostic.Code.UnsupportedData && "customFields" in it.message })
        assertTrue(result.diagnostics.any { it.code == TrelloImportDiagnostic.Code.UnsupportedData && "attachments" in it.message })
    }

    @Test
    fun partialExportKeepsValidRecordsAndReportsSkippedOrUnmappedData() {
        val result = parser.parse(fixture("partial-board.json"))
        val board = assertNotNull(result.board)

        assertEquals(1, board.lists.size)
        assertEquals(listOf("card-kept", "card-orphan"), board.cards.map { it.sourceId })
        assertEquals("list-missing", board.cards.last().sourceListId)
        assertTrue(result.diagnostics.any { it.code == TrelloImportDiagnostic.Code.MissingPosition })
        assertTrue(result.diagnostics.any { it.code == TrelloImportDiagnostic.Code.InvalidRecord })
        assertEquals(3, result.diagnostics.count { it.code == TrelloImportDiagnostic.Code.MissingReference })
        assertTrue(result.diagnostics.any { it.code == TrelloImportDiagnostic.Code.UnsupportedData })
    }

    @Test
    fun rejectsWorkspaceAndMalformedJsonWithBlockingDiagnostics() {
        val workspace = parser.parse("""{"id":"workspace","name":"Workspace","boards":[]}""")
        assertNull(workspace.board)
        assertEquals(TrelloImportDiagnostic.Code.UnsupportedExport, workspace.diagnostics.single().code)
        assertEquals(TrelloImportDiagnostic.Severity.Error, workspace.diagnostics.single().severity)

        val malformed = parser.parse("not json")
        assertNull(malformed.board)
        assertEquals(TrelloImportDiagnostic.Code.InvalidJson, malformed.diagnostics.single().code)
        assertTrue(malformed.diagnostics.single().severity == TrelloImportDiagnostic.Severity.Error)
    }

    @Test
    fun missingRequiredCollectionsAreReportedWithoutDiscardingTheBoard() {
        val result = parser.parse("""{"id":"empty","name":"Empty"}""")

        assertNotNull(result.board)
        assertEquals(setOf("lists", "cards"), result.diagnostics.map { it.path }.toSet())
        assertTrue(result.diagnostics.all { it.code == TrelloImportDiagnostic.Code.MissingSection })
    }

    @Test
    fun reportsTrelloActionHistoryLimit() {
        val actions = (1..1_000).joinToString(",") { """{"id":"action-$it","type":"updateCard"}""" }
        val result = parser.parse("""{"id":"limited","name":"Board","lists":[],"cards":[],"actions":[$actions]}""")
        val board = assertNotNull(result.board)

        assertEquals(1_000, board.sourceActionCount)
        assertEquals(0, board.availableCommentCount)
        assertTrue(board.commentHistoryMayBeTruncated)
        assertTrue(result.diagnostics.any { it.code == TrelloImportDiagnostic.Code.LimitedHistory })
    }
}
