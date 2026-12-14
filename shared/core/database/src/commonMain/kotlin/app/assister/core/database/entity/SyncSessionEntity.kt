package app.assister.core.database.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

/** Only counters and stable result codes. Never store RPC requests, responses or credentials. */
@Entity(tableName = "sync_sessions")
data class SyncSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val account: String,
    val workspace: String,
    val finished: Long,
    val lastSuccess: Long?,
    val accepted: Int,
    val pending: Int,
    val rejected: Int,
    val result: String,
    val revision: Long?,
)
