package app.assister.core.database

import androidx.room3.Room
import androidx.room3.RoomDatabase

internal actual fun roomDatabaseBuilder(file: String): RoomDatabase.Builder<AssisterDatabase> =
    Room.databaseBuilder<AssisterDatabase>(name = file)
