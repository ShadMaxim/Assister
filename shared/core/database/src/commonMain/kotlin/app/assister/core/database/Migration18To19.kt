package app.assister.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val Migration18To19 = object : Migration(18, 19) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_sessions (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                account TEXT NOT NULL, workspace TEXT NOT NULL, finished INTEGER NOT NULL,
                lastSuccess INTEGER, accepted INTEGER NOT NULL, pending INTEGER NOT NULL,
                rejected INTEGER NOT NULL, result TEXT NOT NULL, revision INTEGER
            )
            """.trimIndent(),
        )
    }
}
