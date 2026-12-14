package app.assister.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val Migration21To22 = object : Migration(21, 22) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.prepare("PRAGMA table_info(closed_weeks)").use { columns ->
            while (columns.step()) if (columns.getText(1) == "confirmed") return
        }
        connection.execSQL("ALTER TABLE closed_weeks ADD COLUMN confirmed INTEGER NOT NULL DEFAULT 1")
        // Y11 published card revisions without summary events. Fetch those periods
        // via a fresh snapshot on the next manual sync, retaining the local queue.
        connection.execSQL("DELETE FROM meta WHERE key = 'sync.download_revision'")
    }
}
