package app.assister.data.board

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Проверка токенайзеров bundled SQLite на коротком наборе названий проектов и карточек. */
class SearchFtsSpikeTest {
    private val titles = listOf(
        "задача",
        "задачи",
        "Подзадача Android",
        "Задачи Android",
        "Android поиск",
        "Дом",
        "AI",
        "Мир",
    )

    @Test
    fun compareTrigramWithUnicodeWordPrefixes() {
        val db = BundledSQLiteDriver().open(":memory:")
        try {
            db.exec("CREATE VIRTUAL TABLE tri USING fts5(title, tokenize='trigram')")
            db.exec("CREATE VIRTUAL TABLE words USING fts5(title, tokenize='unicode61')")
            db.exec("CREATE TABLE titles(id INTEGER PRIMARY KEY, title TEXT NOT NULL)")
            titles.forEachIndexed { index, title ->
                val rowId = index + 1
                listOf("tri", "words", "titles").forEach { table ->
                    db.prepare("INSERT INTO $table(rowid, title) VALUES (?, ?)").use { statement ->
                        statement.bindLong(1, rowId.toLong())
                        statement.bindText(2, title)
                        statement.step()
                    }
                }
            }

            fun trigram(query: String) = db.matches("tri", query)
            fun prefix(query: String) = db.matches("words", "\"$query\"*")

            assertEquals(listOf("задача", "Подзадача Android"), trigram("задача"))
            assertTrue(trigram("задач").containsAll(listOf("задача", "задачи", "Подзадача Android", "Задачи Android")))
            assertEquals(listOf("задача", "задачи", "Задачи Android"), prefix("задач"))
            assertEquals(listOf("Подзадача Android", "Задачи Android", "Android поиск"), prefix("android"))
            assertTrue(trigram("android").containsAll(listOf("Подзадача Android", "Задачи Android", "Android поиск")))
            assertEquals(emptyList(), trigram("AI"))
            assertEquals(listOf("AI"), prefix("ai"))
            assertEquals(listOf("Дом"), prefix("д"))
            assertEquals(emptyList(), trigram("до"))

            // Кандидаты сортируются после нормализации, независимо от регистра SQLite.
            val ranked = trigram("задач").sortedWith(
                compareBy<String> { if (it.lowercase() == "задач") 0 else if (it.lowercase().startsWith("задач")) 1 else 2 }
                    .thenBy { it.lowercase() },
            )
            assertEquals(listOf("задача", "задачи", "Задачи Android", "Подзадача Android"), ranked)
            assertFalse(prefix("задача").contains("задачи"))
            // Основа задана для проверки результата; стеммер пока не подключён.
            listOf("задача", "задачи").forEach { query ->
                val stem = query.dropLast(1)
                assertTrue(prefix(stem).containsAll(listOf("задача", "задачи")))
            }
            assertEquals(listOf("Мир"), prefix("ми"))
            assertEquals(emptyList(), trigram("ми"))
        } finally {
            db.close()
        }
    }

    private fun SQLiteConnection.exec(sql: String) {
        prepare(sql).use { it.step() }
    }

    private fun SQLiteConnection.matches(table: String, query: String): List<String> =
        prepare("SELECT title FROM $table WHERE $table MATCH ? ORDER BY rowid").use { statement ->
            statement.bindText(1, query)
            buildList { while (statement.step()) add(statement.getText(0)) }
        }
}
