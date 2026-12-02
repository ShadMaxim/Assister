package app.assister.domain.api.repository

import kotlin.time.Instant

interface ProfileExportRepository {
    /** JSON выгрузки профиля (формат версии 1) по согласованному снимку базы. */
    suspend fun buildJson(exportedAt: Instant, appVersion: String): String
}
