package app.assister.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val Migration17To18 = object : Migration(17, 18) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_download_rows (
                source TEXT NOT NULL,
                entity_type TEXT NOT NULL,
                entity_id TEXT NOT NULL,
                data TEXT,
                is_deleted INTEGER NOT NULL,
                operation_id TEXT,
                PRIMARY KEY (source, entity_type, entity_id)
            )
            """.trimIndent(),
        )
    }
}
