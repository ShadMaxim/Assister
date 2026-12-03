package app.assister.core.database

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.dao.BoardDao
import app.assister.core.database.dao.CommentDao
import app.assister.core.database.dao.CardLinkDao
import app.assister.core.database.dao.LabelDao
import app.assister.core.database.dao.ChecklistDao
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import java.nio.file.Files
import java.nio.file.Path

/** Каталог данных desktop-приложения, зависящий от операционной системы. */
object DesktopDataDirectory {
    fun path(): Path = path(
        osName = System.getProperty("os.name"),
        userHome = Path.of(System.getProperty("user.home")),
        appData = System.getenv("APPDATA"),
    )

    internal fun path(osName: String, userHome: Path, appData: String?): Path = when {
        osName.startsWith("Windows", ignoreCase = true) -> {
            val roamingAppData = appData?.takeIf(String::isNotBlank)?.let(Path::of)
                ?: userHome.resolve("AppData").resolve("Roaming")
            roamingAppData.resolve("Assister")
        }

        else -> userHome.resolve("Library").resolve("Application Support").resolve("Assister")
    }

    /** Файл базы Room. База прототипа `assister.db` лежит рядом и не изменяется. */
    fun databaseFile(): Path = path().resolve("assister-room.db")

    fun prototypeFile(): Path = path().resolve("assister.db")
}

@BindingContainer
@ContributesTo(AppScope::class)
object DatabaseBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun database(dispatchers: AppDispatchers): AssisterDatabase {
        val file = DesktopDataDirectory.databaseFile()
        file.parent?.let(Files::createDirectories)
        return Room.databaseBuilder<AssisterDatabase>(name = file.toString())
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
    fun profileExportDao(database: AssisterDatabase): app.assister.core.database.dao.ProfileExportDao = database.profileExportDao()

    @Provides
    fun boardDao(database: AssisterDatabase): BoardDao = database.boardDao()
}
