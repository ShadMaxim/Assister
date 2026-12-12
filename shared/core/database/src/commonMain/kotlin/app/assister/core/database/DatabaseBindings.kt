package app.assister.core.database

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.dao.BoardDao
import app.assister.core.database.dao.CardLinkDao
import app.assister.core.database.dao.ChecklistDao
import app.assister.core.database.dao.CommentDao
import app.assister.core.database.dao.LabelDao
import app.assister.core.database.dao.ProfileExportDao
import app.assister.core.platform.AppDirectories
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** Рабочая база профиля по пути из [AppDirectories] и её DAO. */
@BindingContainer
@ContributesTo(AppScope::class)
object DatabaseBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun database(directories: AppDirectories, dispatchers: AppDispatchers, profile: DatabaseProfile): AssisterDatabase {
        val file = when (profile) {
            DatabaseProfile.Local -> directories.databaseFile
            is DatabaseProfile.Cloud -> directories.cloudDatabaseFile(profile.accountId)
        }
        return buildAssisterDatabase(file, dispatchers.io)
    }

    @Provides
    fun commentDao(database: AssisterDatabase): CommentDao = database.commentDao()

    @Provides
    fun cardLinkDao(database: AssisterDatabase): CardLinkDao = database.cardLinkDao()

    @Provides
    fun labelDao(database: AssisterDatabase): LabelDao = database.labelDao()

    @Provides
    fun checklistDao(database: AssisterDatabase): ChecklistDao = database.checklistDao()

    @Provides
    fun profileExportDao(database: AssisterDatabase): ProfileExportDao = database.profileExportDao()

    @Provides
    fun boardDao(database: AssisterDatabase): BoardDao = database.boardDao()
}
