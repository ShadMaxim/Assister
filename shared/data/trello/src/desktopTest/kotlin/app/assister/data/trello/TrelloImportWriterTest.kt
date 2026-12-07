package app.assister.data.trello

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import app.assister.data.board.RoomBoardRepository
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.time.Clock
import kotlin.time.Instant
import java.nio.file.Files
import java.nio.file.Path

class TrelloImportWriterTest {
    private val database = Room.inMemoryDatabaseBuilder<AssisterDatabase>()
        .setDriver(BundledSQLiteDriver())
        .build()
    private val clock = object : Clock {
        override fun now(): Instant = Instant.parse("2026-12-07T12:00:00Z")
    }

    @AfterTest
    fun closeDatabase() = database.close()

    @Test
    fun writingSameSnapshotTwiceDoesNotDuplicateProjectsOrCards() = runTest {
        val examples = Path.of(requireNotNull(System.getProperty("assister.trelloExamples")))
        val parsed = TrelloJsonParser().parse(Files.readString(examples.resolve("full-board.json")))
        val planner = TrelloImportPlanner()
        val preview = requireNotNull(planner.preview(parsed, listOf(
            TrelloTargetColumn("todo", "К выполнению"),
            TrelloTargetColumn("done", "Готово"),
        )))
        val plan = requireNotNull(planner.plan(preview, preview.suggestedMappings))
        val snapshot = requireNotNull(planner.snapshot(preview, plan))
        val writer = TrelloImportWriter(database, clock)

        assertIs<TrelloImportResult.Imported>(writer.write(snapshot))
        assertEquals(TrelloImportResult.AlreadyImported, writer.write(snapshot))

        val repository = RoomBoardRepository(database.boardDao(), clock, database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())
        val projects = repository.observeProjects().first()
        assertEquals(1, projects.size)
        val board = requireNotNull(repository.observeBoard(projects.single().id).first())
        assertEquals(3, board.columns.sumOf { it.cards.size })
        assertEquals(2, board.columns.sumOf { it.cards.sumOf { card -> card.comments.size } })
    }
}
