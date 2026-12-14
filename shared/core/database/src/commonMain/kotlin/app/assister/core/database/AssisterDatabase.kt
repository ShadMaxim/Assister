package app.assister.core.database

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import app.assister.core.database.dao.BoardDao
import app.assister.core.database.dao.CommentDao
import app.assister.core.database.entity.CardCommentEntity
import app.assister.core.database.entity.UndoActionEntity
import app.assister.core.database.dao.CardLinkDao
import app.assister.core.database.entity.CardLinkEntity
import app.assister.core.database.dao.LabelDao
import app.assister.core.database.entity.LabelEntity
import app.assister.core.database.entity.CardLabelEntity
import app.assister.core.database.dao.ChecklistDao
import app.assister.core.database.entity.ChecklistItemEntity
import app.assister.core.database.entity.CardEntity
import app.assister.core.database.entity.WeekSummaryCardEntity
import app.assister.core.database.entity.ClosedWeekEntity
import app.assister.core.database.entity.ClosedWeekProjectEntity
import app.assister.core.database.entity.ColumnEntity
import app.assister.core.database.entity.MetaEntity
import app.assister.core.database.entity.OperationEntity
import app.assister.core.database.entity.SyncQueueEntity
import app.assister.core.database.dao.SyncQueueDao
import app.assister.core.database.dao.SyncDownloadDao
import app.assister.core.database.entity.SyncDownloadRow
import app.assister.core.database.entity.ProjectEntity
import app.assister.core.database.entity.SearchIndexEntity

/**
 * Локальная база Assister. Новая версия схемы — новая `version`, JSON схемы в `schemas/`
 * и миграция с тестом; данные пользователя при миграции не удаляются.
 */
@Database(
    entities = [
        ProjectEntity::class,
        ColumnEntity::class,
        CardEntity::class,
        ChecklistItemEntity::class,
        LabelEntity::class,
        CardLabelEntity::class,
        CardLinkEntity::class,
        CardCommentEntity::class,
        UndoActionEntity::class,
        ClosedWeekEntity::class,
        WeekSummaryCardEntity::class,
        ClosedWeekProjectEntity::class,
        OperationEntity::class,
        SyncQueueEntity::class,
        CardConflictEntity::class,
        SyncDownloadRow::class,
        app.assister.core.database.entity.SyncSessionEntity::class,
        MetaEntity::class,
        SearchIndexEntity::class,
    ],
    version = 22,
)
@ConstructedBy(AssisterDatabaseConstructor::class)
abstract class AssisterDatabase : RoomDatabase() {
    abstract fun syncQueueDao(): SyncQueueDao
    abstract fun syncDownloadDao(): SyncDownloadDao
    abstract fun boardDao(): BoardDao
    abstract fun checklistDao(): ChecklistDao
    abstract fun labelDao(): LabelDao
    abstract fun cardLinkDao(): CardLinkDao
    abstract fun commentDao(): CommentDao
    abstract fun profileExportDao(): app.assister.core.database.dao.ProfileExportDao
}

@Suppress("KotlinNoActualForExpect")
expect object AssisterDatabaseConstructor : RoomDatabaseConstructor<AssisterDatabase>
