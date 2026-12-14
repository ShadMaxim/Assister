package app.assister.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val Migration20To21 = object : Migration(20, 21) {
    override suspend fun migrate(connection: SQLiteConnection) {
        val existing = mutableSetOf<String>()
        connection.prepare("PRAGMA table_info(card_conflicts)").use { statement ->
            while (statement.step()) existing.add(statement.getText(1))
        }
        for (field in listOf("targetWeek", "suggestedWeek")) {
            if (field !in existing) connection.execSQL("ALTER TABLE card_conflicts ADD COLUMN $field TEXT")
        }
    }
}
