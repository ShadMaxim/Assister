package app.assister.core.database

import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.coroutines.CoroutineContext

/** Все миграции схемы по порядку. Новая миграция добавляется только сюда. */
val AssisterMigrations: List<Migration> = listOf(
    Migration1To2,
    Migration2To3,
    Migration3To4,
    Migration4To5,
    Migration5To6,
    Migration6To7,
    Migration7To8,
    Migration8To9,
    Migration9To10,
    Migration10To11,
    Migration11To12,
    Migration12To13,
    Migration13To14,
    Migration14To15,
    Migration15To16,
    Migration16To17,
    Migration17To18,
    Migration18To19,
    Migration19To20,
    Migration20To21,
    Migration21To22,
)

/** Открывает рабочую базу на bundled SQLite со всеми миграциями; запросы выполняются в [queryContext]. */
fun buildAssisterDatabase(file: String, queryContext: CoroutineContext): AssisterDatabase =
    roomDatabaseBuilder(file)
        .addMigrations(*AssisterMigrations.toTypedArray())
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(queryContext)
        .build()

/** Room 3 объявляет `databaseBuilder` только в платформенных source set. */
internal expect fun roomDatabaseBuilder(file: String): RoomDatabase.Builder<AssisterDatabase>
