package app.assister.data.prototype

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.assister.core.database.AssisterDatabase
import kotlin.time.Clock
import kotlin.time.Instant

/** База Room в памяти: тесты не касаются файлов пользователя. */
internal fun inMemoryDatabase(): AssisterDatabase =
    Room.inMemoryDatabaseBuilder<AssisterDatabase>()
        .setDriver(BundledSQLiteDriver())
        .build()

internal class FixedClock(private val instant: Instant = Instant.parse("2026-11-28T12:00:00Z")) : Clock {
    override fun now(): Instant = instant
}
