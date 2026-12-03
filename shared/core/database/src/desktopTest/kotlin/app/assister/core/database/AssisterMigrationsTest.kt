package app.assister.core.database

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class AssisterMigrationsTest {
    /** Один список миграций открывает базу любой версии: цепочка непрерывна и доходит до последней схемы. */
    @Test
    fun migrationsFormContinuousChainToLatestSchema() {
        assertEquals((1 until AssisterMigrations.size + 1).toList(), AssisterMigrations.map { it.startVersion })
        AssisterMigrations.forEach { assertEquals(it.startVersion + 1, it.endVersion) }
        val schemas = File(System.getProperty("assister.schemaDir")).listFiles().orEmpty()
            .mapNotNull { it.nameWithoutExtension.toIntOrNull() }
        assertEquals(schemas.max(), AssisterMigrations.last().endVersion)
    }
}
