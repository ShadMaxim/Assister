package app.assister.data.trello

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrelloImportPlannerTest {
    private val examples = Path.of(requireNotNull(System.getProperty("assister.trelloExamples")))
    private val parser = TrelloJsonParser()
    private val planner = TrelloImportPlanner()

    @Test
    fun previewSuggestsCaseInsensitiveColumnMappingAndExposesCommentCount() {
        val result = parser.parse(Files.readString(examples.resolve("full-board.json")))
        val preview = planner.preview(result, listOf(TrelloTargetColumn("todo", "  К ВЫПОЛНЕНИЮ "), TrelloTargetColumn("done", "Готово")))

        requireNotNull(preview)
        assertEquals(2, preview.suggestedMappings.size)
        assertTrue(preview.unmappedListIds.isEmpty())
        assertEquals(2, preview.availableCommentCount)
        assertFalse(preview.commentHistoryMayBeTruncated)
    }

    @Test
    fun importRequiresEveryListToBeMappedAndProducesStableIds() {
        val result = parser.parse(Files.readString(examples.resolve("full-board.json")))
        val preview = requireNotNull(planner.preview(result, listOf(TrelloTargetColumn("todo", "К выполнению"))))

        assertNull(planner.plan(preview, preview.suggestedMappings))

        val complete = requireNotNull(planner.preview(result, listOf(
            TrelloTargetColumn("todo", "К выполнению"),
            TrelloTargetColumn("done", "Готово"),
        )))
        val first = requireNotNull(planner.plan(complete, complete.suggestedMappings))
        val second = requireNotNull(planner.plan(complete, complete.suggestedMappings))
        assertEquals(first, second)
        assertEquals(3, first.importedCardCount)
        assertEquals("card-report", first.cards.first().sourceId)
    }

    @Test
    fun malformedJsonHasNoPreviewAndCannotChangeAnything() {
        val result = parser.parse("not json")
        assertNull(planner.preview(result, emptyList()))
    }

    @Test
    fun snapshotContainsCardsCommentsAndChecklistsWithStableIds() {
        val result = parser.parse(Files.readString(examples.resolve("full-board.json")))
        val preview = requireNotNull(planner.preview(result, listOf(
            TrelloTargetColumn("todo", "К выполнению"),
            TrelloTargetColumn("done", "Готово"),
        )))
        val plan = requireNotNull(planner.plan(preview, preview.suggestedMappings))
        val snapshot = requireNotNull(planner.snapshot(preview, plan))

        assertEquals("Команда", snapshot.projectName)
        assertEquals(2, snapshot.columns.size)
        assertEquals(3, snapshot.cards.size)
        assertEquals(2, snapshot.cards.sumOf { it.comments.size })
        assertEquals(1, snapshot.cards.sumOf { it.checklists.size })
        assertTrue(snapshot.cards.all { it.id.startsWith("trello:card:") })
        assertEquals(snapshot, planner.snapshot(preview, plan))
    }
}
