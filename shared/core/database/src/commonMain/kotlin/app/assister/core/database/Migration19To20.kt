package app.assister.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val Migration19To20 = object : Migration(19, 20) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """CREATE TABLE IF NOT EXISTS card_conflicts (
                operationId TEXT NOT NULL PRIMARY KEY, account TEXT NOT NULL, workspace TEXT NOT NULL,
                cardId TEXT NOT NULL, title TEXT NOT NULL, columnId TEXT, deletedAt INTEGER NOT NULL,
                proposed TEXT, isTitle INTEGER NOT NULL, seen INTEGER NOT NULL, createdId TEXT
            )""",
        )
    }
}
