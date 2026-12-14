package app.assister.core.database.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlinx.serialization.Serializable

/*
 * Схема рассчитана на синхронизацию (раздел «Платформы и хранение» в PRODUCT_SPEC.md):
 * идентификаторы — UUID с устройства, порядок — строковые ключи сортировки, у записей есть
 * время изменения и отметка удаления. Внешних ключей нет намеренно: при синхронизации строки
 * могут приходить в произвольном порядке (docs/sync-evaluation.md), целостность держит код.
 * Время хранится в миллисекундах эпохи, даты — строкой ISO 8601.
 */

@Entity(tableName = "projects")
@Serializable
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "sort_key") val sortKey: String,
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean,
    @ColumnInfo(defaultValue = "green") val color: String = "green",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
    @ColumnInfo(name = "archived_at") val archivedAt: Long? = null,
)

@Entity(
    tableName = "board_columns",
    indices = [Index("project_id")],
)
@Serializable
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
    indices = [Index("column_id"), Index("archived_week_start"), Index(value = ["recurrence_id", "recurrence_week_start"], unique = true)],
)
@Serializable
data class CardEntity(
    @PrimaryKey val id: String,
    /** Колонка проекта; `null` — карточка во «Входящих» (I01). */
    @ColumnInfo(name = "column_id") val columnId: String?,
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
    @ColumnInfo(name = "archived_sort_key") val archivedSortKey: String? = null,
    /** Как создана карточка: `manual` или `voice` — см. [CardSourceValue]. */
    @ColumnInfo(defaultValue = "manual") val source: String = CardSourceValue.MANUAL,
    /** Устойчивый источник еженедельного экземпляра; `null` — обычная карточка. */
    @ColumnInfo(name = "recurrence_id") val recurrenceId: String? = null,
    /** Неделя, для которой создан этот экземпляр повторения. */
    @ColumnInfo(name = "recurrence_week_start") val recurrenceWeekStart: String? = null,
    /** Время дедлайна в часовом поясе аккаунта; null — только дата. */
    @ColumnInfo(name = "deadline_time") val deadlineTime: String? = null,
)

object CardSourceValue {
    const val MANUAL = "manual"
    const val VOICE = "voice"
}

/** Независимый пункт чек-листа; порядок хранится отдельно от карточки. */
@Entity(tableName = "checklist_items", indices = [Index("card_id")])
@Serializable
data class ChecklistItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "card_id") val cardId: String,
    val title: String,
    @ColumnInfo(name = "sort_key") val sortKey: String,
    @ColumnInfo(name = "is_done") val isDone: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
)

@Entity(tableName = "labels", indices = [Index(value = ["normalized_name"], unique = true)])
@Serializable
data class LabelEntity(
    @PrimaryKey val id: String, val name: String,
    @ColumnInfo(name = "normalized_name") val normalizedName: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
)

@Entity(tableName = "card_labels", indices = [Index(value = ["card_id", "label_id"], unique = true), Index("label_id")])
@Serializable
data class CardLabelEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "card_id") val cardId: String,
    @ColumnInfo(name = "label_id") val labelId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
)

@Entity(tableName = "card_links", indices = [Index("card_id")])
@Serializable
data class CardLinkEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "card_id") val cardId: String,
    val title: String, val url: String,
    @ColumnInfo(name = "sort_key") val sortKey: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
)

@Entity(tableName = "card_comments", indices = [Index("card_id")])
@Serializable
data class CardCommentEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "card_id") val cardId: String,
    val text: String,
    @ColumnInfo(name = "author_id") val authorId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
)

/** Локальная обратимая команда; id задаёт устойчивый порядок действий. */
@Entity(tableName = "undo_actions", indices = [Index("card_id")])
data class UndoActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "card_id") val cardId: String,
    val kind: String,
    @ColumnInfo(name = "previous_column_id") val previousColumnId: String?,
    @ColumnInfo(name = "previous_sort_key") val previousSortKey: String?,
    @ColumnInfo(name = "previous_done") val previousDone: Boolean?,
    @ColumnInfo(name = "previous_done_at") val previousDoneAt: Long?,
    @ColumnInfo(name = "expected_column_id") val expectedColumnId: String?,
    @ColumnInfo(name = "expected_sort_key") val expectedSortKey: String?,
    @ColumnInfo(name = "expected_done") val expectedDone: Boolean?,
    @ColumnInfo(name = "expected_done_at") val expectedDoneAt: Long?,
    @ColumnInfo(name = "expected_deleted_at") val expectedDeletedAt: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "consumed_at") val consumedAt: Long?,
    @ColumnInfo(name = "invalidated_at") val invalidatedAt: Long?,
)

/** Закрытая неделя аккаунта. Закрытие по дате начала недели выполняется один раз. */
@Entity(tableName = "closed_weeks")
@Serializable
data class ClosedWeekEntity(
    @PrimaryKey @ColumnInfo(name = "week_start") val weekStart: String,
    @ColumnInfo(name = "closed_at") val closedAt: Long,
    @ColumnInfo(name = "archived_count") val archivedCount: Int,
    @ColumnInfo(name = "carried_count") val carriedCount: Int,
    @ColumnInfo(name = "raised_count") val raisedCount: Int,
    @ColumnInfo(name = "inbox_archived", defaultValue = "0") val inboxArchived: Int = 0,
    /** Карточки с наибольшим счётчиком переносов — JSON-массив id в порядке доски. */
    @ColumnInfo(name = "most_carried", defaultValue = "[]") val mostCarried: String = "[]",
    @ColumnInfo(defaultValue = "1") val confirmed: Boolean = true,
)

/** Итоги закрытой недели по проекту. */
@Entity(tableName = "closed_week_projects", primaryKeys = ["week_start", "project_id"])
@Serializable
data class ClosedWeekProjectEntity(
    @ColumnInfo(name = "week_start") val weekStart: String,
    @ColumnInfo(name = "project_id") val projectId: String,
    val archived: Int,
    val carried: Int,
    val raised: Int,
)

/** Снимок карточек сводки на момент закрытия недели. */
@Entity(tableName = "week_summary_cards", primaryKeys = ["week_start", "card_id"])
@Serializable
data class WeekSummaryCardEntity(
    @ColumnInfo(name = "week_start") val weekStart: String,
    @ColumnInfo(name = "card_id") val cardId: String,
    val title: String,
    @ColumnInfo(name = "project_name") val projectName: String,
    @ColumnInfo(name = "carry_count") val carryCount: Int,
    val position: Int,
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

/** Транспортный пакет. История операций хранится отдельно и не меняется. */
@Entity(tableName = "sync_queue", indices = [Index(value = ["operation_id"], unique = true)])
data class SyncQueueEntity(
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
    @ColumnInfo(name = "operation_id") val operationId: String,
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "workspace_id") val workspaceId: String,
    @ColumnInfo(name = "protocol_version") val protocolVersion: Int,
    val payload: String,
    val state: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "failure_code") val failureCode: String? = null,
)

/** Локальные настройки и служебные отметки базы, например о переносе данных прототипа. */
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
    const val CHECKLIST_ITEM = "checklist_item"
    const val LABEL = "label"
    const val CARD_LABEL = "card_label"
    const val CARD_LINK = "card_link"
    const val CARD_COMMENT = "card_comment"
    /** Закрытая неделя; id — дата понедельника ISO 8601. */
    const val WEEK = "week"
    /** Настройки аккаунта; id — `local` для локального профиля. */
    const val ACCOUNT = "account"
}

/**
 * Полнотекстовый индекс поиска (S02): основы слов названия и описания проекта или карточки.
 * Текст нормализует `SearchText`; удалённые и архивные записи отсекаются при запросе по исходным таблицам.
 */
@androidx.room3.Fts4(tokenizer = androidx.room3.FtsOptions.TOKENIZER_UNICODE61, notIndexed = ["entity_id", "kind"])
@Entity(tableName = "search_index")
data class SearchIndexEntity(
    @ColumnInfo(name = "entity_id") val entityId: String,
    val kind: String,
    @ColumnInfo(name = "title_terms") val titleTerms: String,
    @ColumnInfo(name = "body_terms") val bodyTerms: String,
)

object SearchKindValue {
    const val PROJECT = "project"
    const val CARD = "card"
}
