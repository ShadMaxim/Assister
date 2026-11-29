package app.assister.core.database.dao

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import app.assister.core.database.entity.UndoActionEntity

data class UndoDisplayRow(
    @Embedded val action: UndoActionEntity,
    @ColumnInfo(name = "display_title") val title: String,
    @ColumnInfo(name = "display_project") val project: String,
    @ColumnInfo(name = "display_column") val column: String,
)
