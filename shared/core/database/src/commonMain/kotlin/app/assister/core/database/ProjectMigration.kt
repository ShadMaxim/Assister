package app.assister.core.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Добавляет цвет проектам, сохраняя данные и ранее записанное закрепление. */
val Migration1To2 = object : Migration(1, 2) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE projects ADD COLUMN color TEXT NOT NULL DEFAULT 'green'")
    }
}

/** Существующие проекты остаются активными. */
val Migration2To3 = object : Migration(2, 3) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE projects ADD COLUMN archived_at INTEGER")
    }
}

/** Добавляет независимые пункты чек-листов, не меняя существующие карточки. */
val Migration3To4 = object : Migration(3, 4) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS checklist_items (id TEXT NOT NULL PRIMARY KEY, card_id TEXT NOT NULL, title TEXT NOT NULL, sort_key TEXT NOT NULL, is_done INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS index_checklist_items_card_id ON checklist_items (card_id)")
    }
}

/** Общие метки и независимые связи с карточками. */
val Migration4To5 = object : Migration(4, 5) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS labels (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, normalized_name TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER)")
        connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_labels_normalized_name ON labels (normalized_name)")
        connection.execSQL("CREATE TABLE IF NOT EXISTS card_labels (id TEXT NOT NULL PRIMARY KEY, card_id TEXT NOT NULL, label_id TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER)")
        connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_card_labels_card_id_label_id ON card_labels (card_id, label_id)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS index_card_labels_label_id ON card_labels (label_id)")
    }
}

/** Именованные ссылки карточек с собственным порядком. */
val Migration5To6 = object : Migration(5, 6) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS card_links (id TEXT NOT NULL PRIMARY KEY, card_id TEXT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, sort_key TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS index_card_links_card_id ON card_links (card_id)")
    }
}

/** Независимые комментарии с автором и временем создания. */
val Migration6To7 = object : Migration(6, 7) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS card_comments (id TEXT NOT NULL PRIMARY KEY, card_id TEXT NOT NULL, text TEXT NOT NULL, author_id TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS index_card_comments_card_id ON card_comments (card_id)")
    }
}

/** Локальные обратимые команды, исходные карточки и журнал сохраняются без изменений. */
val Migration7To8 = object : Migration(7, 8) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS undo_actions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, card_id TEXT NOT NULL, kind TEXT NOT NULL, previous_column_id TEXT, previous_sort_key TEXT, previous_done INTEGER, previous_done_at INTEGER, expected_column_id TEXT, expected_sort_key TEXT, expected_done INTEGER, expected_done_at INTEGER, expected_deleted_at INTEGER, created_at INTEGER NOT NULL, consumed_at INTEGER, invalidated_at INTEGER)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS index_undo_actions_card_id ON undo_actions (card_id)")
    }
}

/** Итоги закрытия по проектам и «Входящим»; закрытые ранее недели получают нулевые значения. */
val Migration8To9 = object : Migration(8, 9) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE closed_weeks ADD COLUMN inbox_archived INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE closed_weeks ADD COLUMN most_carried TEXT NOT NULL DEFAULT '[]'")
        connection.execSQL("CREATE TABLE IF NOT EXISTS closed_week_projects (week_start TEXT NOT NULL, project_id TEXT NOT NULL, archived INTEGER NOT NULL, carried INTEGER NOT NULL, raised INTEGER NOT NULL, PRIMARY KEY(week_start, project_id))")
    }
}


/** Фиксирует доступный порядок старых архивов; новые недели сохраняют порядок при закрытии. */
val Migration9To10 = object : Migration(9, 10) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE cards ADD COLUMN archived_sort_key TEXT")
        connection.execSQL("""
            UPDATE cards SET archived_sort_key =
                COALESCE((SELECT sort_key FROM board_columns WHERE id = cards.column_id), '') || char(31) || sort_key || char(31) || id
            WHERE archived_week_start IS NOT NULL
        """.trimIndent())
    }
}


/** Сводки старых недель восстанавливают доступные текущие данные карточек. */
val Migration10To11 = object : Migration(10, 11) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS week_summary_cards (week_start TEXT NOT NULL, card_id TEXT NOT NULL, title TEXT NOT NULL, project_name TEXT NOT NULL, carry_count INTEGER NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(week_start, card_id))")
        connection.execSQL("""
            INSERT INTO week_summary_cards (week_start, card_id, title, project_name, carry_count, position)
            SELECT w.week_start, c.id, c.title, p.name, c.carry_count, CAST(j.key AS INTEGER)
            FROM closed_weeks w, json_each(w.most_carried) j
            JOIN cards c ON c.id = j.value
            JOIN board_columns col ON col.id = c.column_id
            JOIN projects p ON p.id = col.project_id
        """.trimIndent())
    }
}

/**
 * v12 (I01): `cards.column_id` становится необязательным для карточек «Входящих», появляется источник `source`.
 * SQLite не меняет ограничения столбца на месте, поэтому таблица пересоздаётся с переносом всех строк;
 * у существующих карточек источник — `manual`.
 */
val Migration11To12 = object : Migration(11, 12) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS `cards_new` (`id` TEXT NOT NULL, `column_id` TEXT, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `sort_key` TEXT NOT NULL, `is_done` INTEGER NOT NULL, `done_at` INTEGER, `deadline` TEXT, `carry_count` INTEGER NOT NULL, `archived_week_start` TEXT, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `deleted_at` INTEGER, `archived_sort_key` TEXT, `source` TEXT NOT NULL DEFAULT 'manual', PRIMARY KEY(`id`))")
        connection.execSQL(
            "INSERT INTO cards_new (id, column_id, title, description, sort_key, is_done, done_at, deadline, carry_count, archived_week_start, created_at, updated_at, deleted_at, archived_sort_key, source) " +
                "SELECT id, column_id, title, description, sort_key, is_done, done_at, deadline, carry_count, archived_week_start, created_at, updated_at, deleted_at, archived_sort_key, 'manual' FROM cards",
        )
        connection.execSQL("DROP TABLE cards")
        connection.execSQL("ALTER TABLE cards_new RENAME TO cards")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_cards_column_id` ON `cards` (`column_id`)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_cards_archived_week_start` ON `cards` (`archived_week_start`)")
    }
}

/**
 * v13 (S02): пустой полнотекстовый индекс поиска. Заполняет его `BoardDao.rebuildSearchIndexIfNeeded` при запуске,
 * потому что основы слов вычисляются в Kotlin, а не в SQL.
 */
val Migration12To13 = object : Migration(12, 13) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `search_index` USING FTS4(`entity_id` TEXT NOT NULL, `kind` TEXT NOT NULL, `title_terms` TEXT NOT NULL, `body_terms` TEXT NOT NULL, tokenize=unicode61, notindexed=`entity_id`, notindexed=`kind`)")
    }
}

/** v14 (R06): устойчивый ключ еженедельного экземпляра повторяющейся карточки. */
val Migration13To14 = object : Migration(13, 14) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE cards ADD COLUMN recurrence_id TEXT")
        connection.execSQL("ALTER TABLE cards ADD COLUMN recurrence_week_start TEXT")
        connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_cards_recurrence_id_recurrence_week_start ON cards (recurrence_id, recurrence_week_start)")
    }
}


/** Старые даты остаются датами без указанного времени. */
val Migration14To15 = object : Migration(14, 15) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE cards ADD COLUMN deadline_time TEXT")
    }
}

/** Отдельная очередь: старые записи истории остаются без изменений. */
val Migration15To16 = object : Migration(15, 16) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS `sync_queue` (`sequence` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `operation_id` TEXT NOT NULL, `account_id` TEXT NOT NULL, `workspace_id` TEXT NOT NULL, `protocol_version` INTEGER NOT NULL, `payload` TEXT NOT NULL, `state` TEXT NOT NULL, `created_at` INTEGER NOT NULL)")
        connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_sync_queue_operation_id` ON `sync_queue` (`operation_id`)")
    }
}

/** Existing queued packets are kept, with no error code until the next rejection. */
val Migration16To17 = object : Migration(16, 17) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE sync_queue ADD COLUMN failure_code TEXT")
    }
}
