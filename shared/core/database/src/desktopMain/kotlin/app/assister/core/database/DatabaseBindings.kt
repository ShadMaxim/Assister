package app.assister.core.database

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.dao.BoardDao
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import java.nio.file.Files
import java.nio.file.Path

/** Каталог данных приложения на macOS. Пути Windows и Android появятся вместе с их адаптерами. */
object DesktopDataDirectory {
    fun path(): Path = Path.of(System.getProperty("user.home"), "Library", "Application Support", "Assister")

    /** Файл базы Room. База прототипа `assister.db` лежит рядом и не изменяется. */
    fun databaseFile(): Path = path().resolve("assister-room.db")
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
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(dispatchers.io)
            .build()
    }

    @Provides
    fun boardDao(database: AssisterDatabase): BoardDao = database.boardDao()
}
