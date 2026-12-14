package app.assister.core.database

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "card_conflicts")
data class CardConflictEntity(
    @PrimaryKey val operationId: String,
    val account: String,
    val workspace: String,
    val cardId: String,
    val title: String,
    val columnId: String?,
    val deletedAt: Long,
    val proposed: String?,
    val isTitle: Boolean,
    val seen: Boolean = false,
    val createdId: String? = null,
    val targetWeek: String? = null,
    val suggestedWeek: String? = null,
)
