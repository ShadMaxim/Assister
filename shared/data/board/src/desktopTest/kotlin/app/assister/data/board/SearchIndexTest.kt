package app.assister.data.board

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.AssisterDatabase
import app.assister.core.database.Migration11To12
import app.assister.core.database.Migration12To13
import app.assister.domain.api.model.Board
import app.assister.domain.api.model.CardSource
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.SearchHit
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class SearchIndexTest {
    private val clock = object : Clock { override fun now() = Instant.parse("2026-11-26T10:00:00Z") }
    private val dispatchers = object : AppDispatchers {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val mainImmediate: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.IO
        override val default: CoroutineDispatcher = Dispatchers.Default
    }

    private fun open(path: String) = Room.databaseBuilder<AssisterDatabase>(name = path)
        .addMigrations(*app.assister.core.database.AssisterMigrations.toTypedArray()).setDriver(BundledSQLiteDriver()).build()
    private fun repo(db: AssisterDatabase) =
        RoomBoardRepository(db.boardDao(), clock, db.checklistDao(), db.labelDao(), db.cardLinkDao(), db.commentDao())
    private suspend fun RoomBoardRepository.board(id: ProjectId): Board = assertNotNull(observeBoard(id).first())
    private suspend fun RoomBoardRepository.titles(query: String) = search(query).map { it.title }

    private fun withDatabase(block: suspend (String) -> Unit) = runTest {
        val dir = Files.createTempDirectory("assister-search")
        try { block(dir.resolve("db").toString()) } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun indexFollowsCreateEditDeleteAndRestore() = withDatabase { path ->
        val db = open(path)
        try {
            val repo = repo(db)
            val project = repo.createProject("Задачи Android")
            val column = repo.board(project).columns.first().id
            repo.addCard(column, "Подготовить задачу")
            val card = repo.board(project).columns.first().cards.single().id
            assertNotNull(repo.addInboxCard("Купить батарейки", CardSource.Manual))

            // Новая запись находится сразу, по любой словоформе.
            assertEquals(listOf("Задачи Android", "Подготовить задачу"), repo.titles("задача"))
            assertEquals(listOf("Купить батарейки"), repo.titles("батарейка"))
            assertEquals(emptyList(), repo.titles("   "))

            // Старый заголовок после правки исчезает, новый и описание находятся.
            assertTrue(repo.setCardTitle(card, "Обновить экран поиска"))
            assertTrue(repo.setCardDescription(card, "Проверить фокус и стрелки"))
            assertEquals(listOf("Задачи Android"), repo.titles("задачу"))
            assertEquals(listOf("Обновить экран поиска"), repo.titles("экраны"))
            assertEquals(listOf("Обновить экран поиска"), repo.titles("стрелка"))

            // Удалённое исключено, восстановленное снова находится.
            assertTrue(repo.deleteCard(card))
            assertEquals(emptyList(), repo.titles("экран"))

            // Архивный проект и его карточки помечены, удалённый проект исключён вместе с карточками.
            repo.addCard(column, "Задача в архиве")
            repo.archiveProject(project)
            val hits = repo.search("задача")
            assertEquals(listOf(true, true), hits.map { it.isArchived })
            assertTrue(repo.deleteArchivedProject(project))
            assertEquals(emptyList(), repo.titles("задача"))
        } finally { db.close() }
    }

    @Test fun orderIsExactThenPrefixThenRest() = withDatabase { path ->
        val db = open(path)
        try {
            val repo = repo(db)
            val project = repo.createProject("Личное")
            val column = repo.board(project).columns.first().id
            listOf("Старая задача", "Задачи на неделю", "Задача", "задачи").forEach { repo.addCard(column, it) }
            val hits = repo.search("Задачи")
            assertEquals(listOf("Задача", "задачи", "Задачи на неделю", "Старая задача"), hits.map { it.title })
            val first = hits.first() as SearchHit.CardHit
            assertEquals(project, first.projectId); assertEquals("Личное", first.projectName); assertFalse(first.isArchived)
            assertEquals(listOf("Старая задача"), repo.titles("ста зад"))
        } finally { db.close() }
    }

    @Test fun migrationFromV12KeepsDataAndRebuildFillsIndexOnce() = withDatabase { path ->
        var db = open(path)
        val repo = repo(db)
        val project = repo.createProject("Проекты дома")
        repo.addCard(repo.board(project).columns.first().id, "Починить кран")
        db.close()
        // Возвращаем базу к v12: без таблицы индекса и отметки версии.
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { sql ->
                sql.execute("DROP TABLE search_index")
                sql.execute("DROP INDEX index_cards_recurrence_id_recurrence_week_start")
                sql.execute("ALTER TABLE cards DROP COLUMN recurrence_id")
                sql.execute("ALTER TABLE cards DROP COLUMN recurrence_week_start")
                sql.execute("ALTER TABLE cards DROP COLUMN deadline_time")
                sql.execute("DELETE FROM meta WHERE key = 'search_index_version'")
                sql.execute("DROP TABLE IF EXISTS sync_queue")
                sql.execute("PRAGMA user_version = 12")
            }
        }
        db = open(path)
        try {
            val migrated = repo(db)
            assertEquals(emptyList(), migrated.titles("кран"))
            val indexer = SearchIndexer(db.boardDao(), dispatchers)
            assertTrue(indexer.rebuildIfNeeded())
            assertFalse(indexer.rebuildIfNeeded())
            assertEquals(listOf("Починить кран"), migrated.titles("краны"))
            assertEquals(listOf("Проекты дома"), migrated.titles("проект"))
            assertEquals("Починить кран", migrated.board(project).columns.first().cards.single().title)
        } finally { db.close() }
    }
}
