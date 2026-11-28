package app.assister.core.database.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/*
 * Схема рассчитана на синхронизацию (раздел «Платформы и хранение» в PRODUCT_SPEC.md):
 * идентификаторы — UUID с устройства, порядок — строковые ключи сортировки, у записей есть
 * время изменения и отметка удаления. Внешних ключей нет намеренно: при синхронизации строки
 * могут приходить в произвольном порядке (docs/sync-evaluation.md), целостность держит код.
 * Время хранится в миллисекундах эпохи, даты — строкой ISO 8601.
 */

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "sort_key") val sortKey: String,
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
)

@Entity(
    tableName = "board_columns",
    indices = [Index("project_id")],
)
data class ColumnEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "project_id") val projectId: String,
    val title: String,
    /** Назначение колонки — см. [ColumnKindValue]. Закрытие недели опирается на него, а не на название. */
    val kind: String,
    @ColumnInfo(name = "sort_key") val sortKey: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
)

@Entity(
    tableName = "cards",
    indices = [Index("column_id"), Index("archived_week_start")],
)
data class CardEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "column_id") val columnId: String,
    val title: String,
    val description: String,
    @ColumnInfo(name = "sort_key") val sortKey: String,
    @ColumnInfo(name = "is_done") val isDone: Boolean,
    @ColumnInfo(name = "done_at") val doneAt: Long?,
    /** Дедлайн — дата ISO 8601. Хранится отдельно от плановой недели и при переносе не меняется. */
    val deadline: String?,
    /** Сколько раз карточка автоматически переезжала на новую неделю. */
    @ColumnInfo(name = "carry_count") val carryCount: Int,
    /** Понедельник закрытой недели, в архиве которой лежит карточка; `null` — карточка на доске. */
    @ColumnInfo(name = "archived_week_start") val archivedWeekStart: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
)

/** Закрытая неделя аккаунта. Закрытие по дате начала недели выполняется один раз. */
@Entity(tableName = "closed_weeks")
data class ClosedWeekEntity(
    @PrimaryKey @ColumnInfo(name = "week_start") val weekStart: String,
    @ColumnInfo(name = "closed_at") val closedAt: Long,
    @ColumnInfo(name = "archived_count") val archivedCount: Int,
    @ColumnInfo(name = "carried_count") val carriedCount: Int,
    @ColumnInfo(name = "raised_count") val raisedCount: Int,
)

/**
 * Журнал операций: каждая запись в тех же транзакциях, что и данные. Служит очередью
 * отправки на сервер ([syncedAt] = `null`) и историей карточки. Операция задаёт целевое
 * значение поля, а не изменение; отмена действия — новая операция с прежним значением.
 */
@Entity(
    tableName = "operations",
    indices = [Index("entity_id"), Index("synced_at")],
)
data class OperationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    /** `create`, `set` или `delete` — см. [OperationAction]. */
    val action: String,
    /** Поле для `set`; `null` для `create` и `delete`. */
    val field: String?,
    val value: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "synced_at") val syncedAt: Long?,
)

/** Служебные отметки базы, например о выполненном переносе данных прототипа. */
@Entity(tableName = "meta")
data class MetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

object ColumnKindValue {
    const val CURRENT_WEEK = "current_week"
    const val NEXT_WEEK = "next_week"
    const val LATER = "later"
    const val CUSTOM = "custom"
}

object OperationAction {
    const val CREATE = "create"
    const val SET = "set"
    const val DELETE = "delete"
}

object EntityType {
    const val PROJECT = "project"
    const val COLUMN = "column"
    const val CARD = "card"
}
