package app.assister.core.database

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.dao.BoardDao
import app.assister.core.database.dao.CardLinkDao
import app.assister.core.database.dao.ChecklistDao
import app.assister.core.database.dao.CommentDao
import app.assister.core.database.dao.LabelDao
import app.assister.core.database.dao.ProfileExportDao
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import java.io.File

/** Каталог локального профиля во внутреннем хранилище приложения. */
object AndroidDataDirectory {
    fun databaseFile(context: Context): File = File(context.filesDir, "profiles/local/assister-room.db")
}

@BindingContainer
@ContributesTo(AppScope::class)
object AndroidDatabaseBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun database(context: Context, dispatchers: AppDispatchers): AssisterDatabase {
        val file = AndroidDataDirectory.databaseFile(context)
        file.parentFile?.mkdirs()
        return Room.databaseBuilder<AssisterDatabase>(name = file.absolutePath)
            .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8, Migration8To9, Migration9To10, Migration10To11, Migration11To12, Migration12To13)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(dispatchers.io)
            .build()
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
