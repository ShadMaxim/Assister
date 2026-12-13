package app.assister.core.database.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity

/** Rows received from the server, staged during a snapshot or saved before replacing legacy data. */
@Entity(tableName = "sync_download_rows", primaryKeys = ["source", "entity_type", "entity_id"])
data class SyncDownloadRow(
    val source: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    val data: String?,
    @ColumnInfo(name = "is_deleted") val isDeleted: Boolean,
    @ColumnInfo(name = "operation_id") val operationId: String?,
) {
    companion object {
        const val SERVER = "server"
        const val SNAPSHOT = "snapshot"
        const val LEGACY = "legacy"
    }
}
