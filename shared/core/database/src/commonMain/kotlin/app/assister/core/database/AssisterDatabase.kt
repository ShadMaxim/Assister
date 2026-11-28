package app.assister.core.database

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import app.assister.core.database.dao.BoardDao
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.ClosedWeekEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.MetaEntity
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.ProjectEntity

/**
 * Локальная база Assister. Новая версия схемы — новая `version`, JSON схемы в `schemas/`
 * и миграция с тестом; данные пользователя при миграции не удаляются.
 */
@Database(
    entities = [
        ProjectEntity::class,
        ColumnEntity::class,
        CardEntity::class,
        ClosedWeekEntity::class,
        OperationEntity::class,
        MetaEntity::class,
    ],
    version = 1,
)
@ConstructedBy(AssisterDatabaseConstructor::class)
abstract class AssisterDatabase : RoomDatabase() {
    abstract fun boardDao(): BoardDao
}

@Suppress("KotlinNoActualForExpect")
expect object AssisterDatabaseConstructor : RoomDatabaseConstructor<AssisterDatabase>
