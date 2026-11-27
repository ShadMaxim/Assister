package app.assister

import java.nio.file.Files
import java.sql.DriverManager
import java.util.UUID

data class Project(val id: String, val name: String)
data class BoardColumn(val id: String, val title: String)
data class Card(val id: String, val columnId: String, val title: String, val done: Boolean)

class BoardStore {
    private val connection = run {
        val directory = java.nio.file.Path.of(System.getProperty("user.home"), "Library", "Application Support", "Assister")
        Files.createDirectories(directory)
        DriverManager.getConnection("jdbc:sqlite:${directory.resolve("assister.db")}")
    }

    init {
        connection.createStatement().use { statement ->
            statement.execute("PRAGMA foreign_keys = ON")
            statement.execute("CREATE TABLE IF NOT EXISTS projects (id TEXT PRIMARY KEY, name TEXT NOT NULL)")
            statement.execute("CREATE TABLE IF NOT EXISTS columns (id TEXT PRIMARY KEY, project_id TEXT NOT NULL REFERENCES projects(id), title TEXT NOT NULL, position INTEGER NOT NULL)")
            statement.execute("CREATE TABLE IF NOT EXISTS cards (id TEXT PRIMARY KEY, column_id TEXT NOT NULL REFERENCES columns(id), title TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0)")
        }
    }

    fun projects(): List<Project> = connection.createStatement().use { statement ->
        statement.executeQuery("SELECT id, name FROM projects ORDER BY rowid").use { rows ->
            buildList { while (rows.next()) add(Project(rows.getString(1), rows.getString(2))) }
        }
    }

    fun createProject(name: String) {
        val id = UUID.randomUUID().toString()
        connection.autoCommit = false
        try {
            connection.prepareStatement("INSERT INTO projects VALUES (?, ?)").use {
                it.setString(1, id); it.setString(2, name); it.executeUpdate()
            }
            listOf("Текущая неделя", "Следующая неделя", "Позже").forEachIndexed { index, title ->
                insertColumn(id, title, index)
            }
            connection.commit()
        } catch (error: Exception) {
            connection.rollback()
            throw error
        } finally {
            connection.autoCommit = true
        }
    }

    private fun insertColumn(projectId: String, title: String, position: Int) {
        connection.prepareStatement("INSERT INTO columns VALUES (?, ?, ?, ?)").use {
            it.setString(1, UUID.randomUUID().toString()); it.setString(2, projectId)
            it.setString(3, title); it.setInt(4, position); it.executeUpdate()
        }
    }

    fun addColumn(projectId: String, title: String) = insertColumn(projectId, title, columns(projectId).size)

    fun columns(projectId: String): List<BoardColumn> = connection.prepareStatement("SELECT id, title FROM columns WHERE project_id = ? ORDER BY position").use { statement ->
        statement.setString(1, projectId)
        statement.executeQuery().use { rows -> buildList { while (rows.next()) add(BoardColumn(rows.getString(1), rows.getString(2))) } }
    }

    fun cards(projectId: String): List<Card> = connection.prepareStatement("SELECT cards.id, column_id, cards.title, done FROM cards JOIN columns ON columns.id = cards.column_id WHERE columns.project_id = ? ORDER BY cards.rowid").use { statement ->
        statement.setString(1, projectId)
        statement.executeQuery().use { rows -> buildList { while (rows.next()) add(Card(rows.getString(1), rows.getString(2), rows.getString(3), rows.getBoolean(4))) } }
    }

    fun addCard(columnId: String, title: String) {
        connection.prepareStatement("INSERT INTO cards (id, column_id, title) VALUES (?, ?, ?)").use {
            it.setString(1, UUID.randomUUID().toString()); it.setString(2, columnId); it.setString(3, title); it.executeUpdate()
        }
    }

    fun setDone(id: String, done: Boolean) {
        connection.prepareStatement("UPDATE cards SET done = ? WHERE id = ?").use {
            it.setBoolean(1, done); it.setString(2, id); it.executeUpdate()
        }
    }
}
