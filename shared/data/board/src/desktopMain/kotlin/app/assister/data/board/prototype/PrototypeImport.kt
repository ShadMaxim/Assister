package app.assister.data.board.prototype

import app.assister.core.database.DesktopDataDirectory
import app.assister.core.database.dao.BoardDao
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.ColumnKindValue
import app.assister.core.database.entity.MetaEntity
import app.assister.core.database.entity.ProjectEntity
import app.assister.data.board.RoomBoardRepository
import app.assister.data.board.SortKeys
import dev.zacsweers.metro.Inject
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.time.Clock
import org.sqlite.SQLiteConfig

/** Результат переноса данных первого прототипа. */
sealed interface PrototypeImportResult {
    /** Перенос уже выполнялся раньше — повторно ничего не делается. */
    data object AlreadyDone : PrototypeImportResult

    /** Файла прототипа нет или в новой базе уже есть данные: переносить нечего или некуда. */
    data class Skipped(val reason: String) : PrototypeImportResult

    data class Imported(val projects: Int, val columns: Int, val cards: Int) : PrototypeImportResult
}

/**
 * Однократный перенос данных первого прототипа (SQLite JDBC) в базу Room.
 *
 * Файл прототипа открывается только на чтение и не изменяется — он остаётся резервной копией.
 * Сохраняются идентификаторы и порядок: проекты — по порядку создания, колонки — по позиции,
 * карточки — по порядку добавления. Назначение системных колонок восстанавливается по названию
 * на позиции 0–2. Перенос идёт одной транзакцией вместе с отметкой в `meta`, поэтому при сбое
 * новая база остаётся пустой, а следующий запуск повторит перенос.
 */
@Inject
class PrototypeImport(
    private val dao: BoardDao,
    private val clock: Clock,
) {
    suspend fun importIfNeeded(prototypeFile: Path = DesktopDataDirectory.path().resolve(PROTOTYPE_FILE)): PrototypeImportResult {
        if (dao.meta(MARKER_KEY) != null) return PrototypeImportResult.AlreadyDone
        if (!Files.isRegularFile(prototypeFile)) {
            return PrototypeImportResult.Skipped("нет файла прототипа")
        }
        if (dao.projectCount() > 0) {
            dao.putMeta(MetaEntity(MARKER_KEY, "skipped: new database already has projects"))
            return PrototypeImportResult.Skipped("в новой базе уже есть проекты")
        }

        val snapshot = readPrototype(prototypeFile)
        val now = clock.now().toEpochMilliseconds()
        val projects = snapshot.projects.zip(SortKeys.sequence(snapshot.projects.size)) { project, sortKey ->
            ProjectEntity(project.id, project.name, sortKey, isPinned = false, createdAt = now, updatedAt = now, deletedAt = null)
        }
        val columns = snapshot.columns.groupBy { it.projectId }.flatMap { (_, projectColumns) ->
            projectColumns.sortedBy { it.position }.zip(SortKeys.sequence(projectColumns.size)) { column, sortKey ->
                ColumnEntity(
                    id = column.id,
                    projectId = column.projectId,
                    title = column.title,
                    kind = kindOf(column),
                    sortKey = sortKey,
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null,
                )
            }
        }
        val cards = snapshot.cards.groupBy { it.columnId }.flatMap { (_, columnCards) ->
            columnCards.zip(SortKeys.sequence(columnCards.size)) { card, sortKey ->
                CardEntity(
                    id = card.id,
                    columnId = card.columnId,
                    title = card.title,
                    description = "",
                    sortKey = sortKey,
                    isDone = card.isDone,
                    // Прототип не хранил время выполнения.
                    doneAt = null,
                    deadline = null,
                    carryCount = 0,
                    archivedWeekStart = null,
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null,
                )
            }
        }
        val marker = MetaEntity(MARKER_KEY, "imported ${projects.size}/${columns.size}/${cards.size} at $now")
        dao.importSnapshot(projects, columns, cards, marker)
        return PrototypeImportResult.Imported(projects.size, columns.size, cards.size)
    }

    private fun kindOf(column: PrototypeColumn): String {
        val expected = RoomBoardRepository.SYSTEM_COLUMNS.getOrNull(column.position)
        return if (expected != null && expected.first == column.title) expected.second else ColumnKindValue.CUSTOM
    }

    private data class PrototypeProject(val id: String, val name: String)

    private data class PrototypeColumn(val id: String, val projectId: String, val title: String, val position: Int)

    private data class PrototypeCard(val id: String, val columnId: String, val title: String, val isDone: Boolean)

    private data class PrototypeSnapshot(
        val projects: List<PrototypeProject>,
        val columns: List<PrototypeColumn>,
        val cards: List<PrototypeCard>,
    )

    /** Чтение в режиме только для чтения: SQLite не создаёт и не меняет ничего в файле прототипа. */
    private fun readPrototype(file: Path): PrototypeSnapshot {
        val properties = SQLiteConfig().apply { setReadOnly(true) }.toProperties()
        return DriverManager.getConnection("jdbc:sqlite:$file", properties).use { connection ->
            connection.createStatement().use { statement ->
                val projects = statement.executeQuery("SELECT id, name FROM projects ORDER BY rowid").use { rows ->
                    buildList { while (rows.next()) add(PrototypeProject(rows.getString(1), rows.getString(2))) }
                }
                val columns = statement.executeQuery("SELECT id, project_id, title, position FROM columns ORDER BY project_id, position").use { rows ->
                    buildList { while (rows.next()) add(PrototypeColumn(rows.getString(1), rows.getString(2), rows.getString(3), rows.getInt(4))) }
                }
                val cards = statement.executeQuery("SELECT id, column_id, title, done FROM cards ORDER BY rowid").use { rows ->
                    buildList { while (rows.next()) add(PrototypeCard(rows.getString(1), rows.getString(2), rows.getString(3), rows.getBoolean(4))) }
                }
                PrototypeSnapshot(projects, columns, cards)
            }
        }
    }

    companion object {
        const val PROTOTYPE_FILE = "assister.db"
        const val MARKER_KEY = "prototype_import"
    }
}
