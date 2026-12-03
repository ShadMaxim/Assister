package app.assister.domain.impl.usecase

import app.assister.core.files.FileWriter
import app.assister.core.platform.AppInfo
import app.assister.domain.api.export.ExportProfileResult
import app.assister.domain.api.repository.ProfileExportRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class ExportProfileUseCaseTest {
    private val clock = object : Clock { override fun now() = Instant.parse("2026-12-02T09:30:00Z") }
    private val appInfo = object : AppInfo { override val version = "1.0.0" }
    private val repository = object : ProfileExportRepository {
        override suspend fun buildJson(exportedAt: Instant, appVersion: String) = "{\"v\":\"$appVersion\",\"t\":\"$exportedAt\"}"
    }

    @Test fun writesJsonToDestination() = runTest {
        val written = mutableMapOf<String, String>()
        val writer = object : FileWriter { override suspend fun writeText(path: String, content: String) { written[path] = content } }
        val result = DefaultExportProfileUseCase(repository, writer, appInfo, clock)("/x/out.json")
        assertEquals(ExportProfileResult.Success("/x/out.json"), result)
        assertEquals("{\"v\":\"1.0.0\",\"t\":\"2026-12-02T09:30:00Z\"}", written["/x/out.json"])
    }

    @Test fun writerFailureBecomesFailureResult() = runTest {
        val writer = object : FileWriter { override suspend fun writeText(path: String, content: String) = error("диск недоступен") }
        val result = DefaultExportProfileUseCase(repository, writer, appInfo, clock)("/x/out.json")
        assertEquals("диск недоступен", assertIs<ExportProfileResult.Failure>(result).message)
    }
}
