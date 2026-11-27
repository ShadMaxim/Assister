package app.assister.data.prototype

import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

/**
 * База прототипа на SQLite JDBC. Схема и файл совпадают с первым прототипом, чтобы его данные
 * открывались без миграции. Заменяется Room KMP на этапе 1 вместе с проверяемым переносом данных.
 *
 * Методы блокирующие и не потокобезопасные: вызывать только с одного потока ввода-вывода.
 */
class PrototypeDatabase private constructor(private val connection: Connection) {

    internal data class ColumnRow(val id: String, val title: String, val position: Int)

    internal data class CardRow(val id: String, val columnId: String, val title: String, val isDone: Boolean)

    internal fun projects(): List<Pair<String, String>> =
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT id, name FROM projects ORDER BY rowid").use { rows ->
                buildList { while (rows.next()) add(rows.getString(1) to rows.getString(2)) }
            }
        }

    internal fun projectName(projectId: String): String? =
        connection.prepareStatement("SELECT name FROM projects WHERE id = ?").use { statement ->
            statement.setString(1, projectId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getString(1) else null }
        }

    internal fun columns(projectId: String): List<ColumnRow> =
        connection.prepareStatement("SELECT id, title, position FROM columns WHERE project_id = ? ORDER BY position").use { statement ->
            statement.setString(1, projectId)
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(ColumnRow(rows.getString(1), rows.getString(2), rows.getInt(3))) }
            }
        }

    internal fun cards(projectId: String): List<CardRow> =
        connection.prepareStatement(
            "SELECT cards.id, column_id, cards.title, done FROM cards " +
                "JOIN columns ON columns.id = cards.column_id WHERE columns.project_id = ? ORDER BY cards.rowid",
        ).use { statement ->
            statement.setString(1, projectId)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) add(CardRow(rows.getString(1), rows.getString(2), rows.getString(3), rows.getBoolean(4)))
                }
            }
        }

    internal fun createProject(name: String): String {
        val id = UUID.randomUUID().toString()
        transaction {
            connection.prepareStatement("INSERT INTO projects VALUES (?, ?)").use {
                it.setString(1, id)
                it.setString(2, name)
                it.executeUpdate()
            }
            DEFAULT_COLUMNS.forEachIndexed { position, title -> insertColumn(id, title, position) }
        }
        return id
    }

    internal fun addColumn(projectId: String, title: String) {
        transaction { insertColumn(projectId, title, columns(projectId).size) }
    }

    internal fun addCard(columnId: String, title: String) {
        connection.prepareStatement("INSERT INTO cards (id, column_id, title) VALUES (?, ?, ?)").use {
            it.setString(1, UUID.randomUUID().toString())
            it.setString(2, columnId)
            it.setString(3, title)
            it.executeUpdate()
        }
    }

    internal fun setDone(cardId: String, isDone: Boolean) {
        connection.prepareStatement("UPDATE cards SET done = ? WHERE id = ?").use {
            it.setBoolean(1, isDone)
            it.setString(2, cardId)
            it.executeUpdate()
        }
    }

    private fun insertColumn(projectId: String, title: String, position: Int) {
        connection.prepareStatement("INSERT INTO columns VALUES (?, ?, ?, ?)").use {
            it.setString(1, UUID.randomUUID().toString())
            it.setString(2, projectId)
            it.setString(3, title)
            it.setInt(4, position)
            it.executeUpdate()
        }
    }

    private inline fun transaction(block: () -> Unit) {
        connection.autoCommit = false
        try {
            block()
            connection.commit()
        } catch (error: Exception) {
            connection.rollback()
            throw error
        } finally {
            connection.autoCommit = true
        }
    }

    companion object {
        /** Названия системных колонок в порядке позиций 0–2, как их создаёт прототип. */
        internal val DEFAULT_COLUMNS = listOf("Текущая неделя", "Следующая неделя", "Позже")

        /** Файл базы прототипа на macOS. На других платформах путь появится вместе с их адаптерами. */
        fun defaultFile(): Path =
            Path.of(System.getProperty("user.home"), "Library", "Application Support", "Assister", "assister.db")

        fun open(file: Path): PrototypeDatabase {
            file.parent?.let(Files::createDirectories)
            val connection = DriverManager.getConnection("jdbc:sqlite:$file")
            connection.createStatement().use { statement ->
                statement.execute("PRAGMA foreign_keys = ON")
                statement.execute("CREATE TABLE IF NOT EXISTS projects (id TEXT PRIMARY KEY, name TEXT NOT NULL)")
                statement.execute(
                    "CREATE TABLE IF NOT EXISTS columns (id TEXT PRIMARY KEY, project_id TEXT NOT NULL REFERENCES projects(id), " +
                        "title TEXT NOT NULL, position INTEGER NOT NULL)",
                )
                statement.execute(
                    "CREATE TABLE IF NOT EXISTS cards (id TEXT PRIMARY KEY, column_id TEXT NOT NULL REFERENCES columns(id), " +
                        "title TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0)",
                )
            }
            return PrototypeDatabase(connection)
        }
    }
}
