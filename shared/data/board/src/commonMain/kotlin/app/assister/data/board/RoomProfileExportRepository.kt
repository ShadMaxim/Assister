package app.assister.data.board

import app.assister.core.database.dao.ProfileExportDao
import app.assister.domain.api.repository.ProfileExportRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlin.time.Instant

@ContributesBinding(AppScope::class)
class RoomProfileExportRepository(private val dao: ProfileExportDao) : ProfileExportRepository {
    override suspend fun buildJson(exportedAt: Instant, appVersion: String): String =
        buildProfileJson(dao.snapshot(), exportedAt, appVersion)
}
