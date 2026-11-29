package app.assister.data.board.prototype

import app.assister.data.board.FixedClock
import app.assister.data.board.RoomBoardRepository
import app.assister.data.board.inMemoryDatabase
import app.assister.domain.api.model.ColumnKind
import app.assister.domain.api.model.ProjectId
import app.assister.domain.api.model.ProjectColor
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

/** Файл прототипа собирается во временном каталоге той же схемой, что у первого прототипа. */
class PrototypeImportTest {
    private val directory = Files.createTempDirectory("assister-import-test")
    private val prototypeFile = directory.resolve("assister.db")
    private val database = inMemoryDatabase()
    private val dao = database.boardDao()
    private val import = PrototypeImport(dao, FixedClock())
    private val repository = RoomBoardRepository(dao, FixedClock(), database.checklistDao(), database.labelDao(), database.cardLinkDao(), database.commentDao())

    @AfterTest
    fun tearDown() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    @Test
    fun importKeepsIdsOrderKindsAndStatus() = runTest {
        writePrototype(prototypeFile)

        val result = import.importIfNeeded(prototypeFile)

        assertEquals(PrototypeImportResult.Imported(projects = 2, columns = 7, cards = 4), result)
        assertEquals(listOf("p1" to "Android", "p2" to "Assister"), repository.observeProjects().first().map { it.id.value to it.name })
        assertEquals(listOf(ProjectColor.Green, ProjectColor.Green), repository.observeProjects().first().map { it.color })
        assertEquals(listOf(false, false), repository.observeProjects().first().map { it.isPinned })
        val android = assertNotNull(repository.observeBoard(ProjectId("p1")).first())
        assertEquals(listOf("c1", "c2", "c3", "c4"), android.columns.map { it.id.value })
        assertEquals(
            listOf(ColumnKind.CurrentWeek, ColumnKind.NextWeek, ColumnKind.Later, ColumnKind.Custom),
            android.columns.map { it.kind },
        )
        val current = android.columns.first().cards
        assertEquals(listOf("k1", "k2", "k3"), current.map { it.id.value })
        assertEquals(listOf(false, true, false), current.map { it.isDone })
        assertEquals("На проверке", android.columns.last().title)
        val assister = assertNotNull(repository.observeBoard(ProjectId("p2")).first())
        assertEquals(listOf("Схема БД"), assister.columns.first().cards.map { it.title })
    }

    @Test
    fun prototypeFileStaysUntouched() = runTest {
        writePrototype(prototypeFile)
        val before = sha256(prototypeFile)

        import.importIfNeeded(prototypeFile)

        assertContentEquals(before, sha256(prototypeFile))
    }

    @Test
    fun secondRunDoesNothing() = runTest {
        writePrototype(prototypeFile)
        import.importIfNeeded(prototypeFile)

        assertEquals(PrototypeImportResult.AlreadyDone, import.importIfNeeded(prototypeFile))
        assertEquals(2, repository.observeProjects().first().size)
    }

    @Test
    fun existingDataIsNotMergedWithPrototype() = runTest {
        writePrototype(prototypeFile)
        repository.createProject("Новый")

        assertIs<PrototypeImportResult.Skipped>(import.importIfNeeded(prototypeFile))
        assertEquals(listOf("Новый"), repository.observeProjects().first().map { it.name })
    }

    @Test
    fun missingPrototypeIsSkippedWithoutCreatingFile() = runTest {
        assertIs<PrototypeImportResult.Skipped>(import.importIfNeeded(prototypeFile))
        assertEquals(false, Files.exists(prototypeFile))
    }

    private fun writePrototype(file: Path) {
        DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("CREATE TABLE projects (id TEXT PRIMARY KEY, name TEXT NOT NULL)")
                statement.execute("CREATE TABLE columns (id TEXT PRIMARY KEY, project_id TEXT NOT NULL REFERENCES projects(id), title TEXT NOT NULL, position INTEGER NOT NULL)")
                statement.execute("CREATE TABLE cards (id TEXT PRIMARY KEY, column_id TEXT NOT NULL REFERENCES columns(id), title TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0)")
                statement.execute("INSERT INTO projects VALUES ('p1', 'Android'), ('p2', 'Assister')")
                // Позиции вставлены не по порядку: порядок задаёт position, а не rowid.
                statement.execute(
                    "INSERT INTO columns VALUES ('c4', 'p1', 'На проверке', 3), ('c1', 'p1', 'Текущая неделя', 0), " +
                        "('c2', 'p1', 'Следующая неделя', 1), ('c3', 'p1', 'Позже', 2), " +
                        "('c5', 'p2', 'Текущая неделя', 0), ('c6', 'p2', 'Следующая неделя', 1), ('c7', 'p2', 'Позже', 2)",
                )
                statement.execute(
                    "INSERT INTO cards VALUES ('k1', 'c1', 'Обновить экран поиска', 0), ('k2', 'c1', 'Ревью MR', 1), " +
                        "('k3', 'c1', 'Проверить авторизацию', 0), ('k4', 'c5', 'Схема БД', 0)",
                )
            }
        }
    }

    private fun sha256(file: Path): ByteArray = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file))
}
