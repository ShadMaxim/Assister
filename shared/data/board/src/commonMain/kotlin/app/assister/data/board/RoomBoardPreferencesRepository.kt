package app.assister.data.board

import app.assister.core.database.dao.BoardDao
import app.assister.domain.api.repository.BoardPreferencesRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.map

/** Настройка хранится отдельно от данных и очереди синхронизации. */
@ContributesBinding(AppScope::class)
class RoomBoardPreferencesRepository(private val dao: BoardDao) : BoardPreferencesRepository {
    override fun observeHideCompleted() = dao.observeMeta(KEY).map { it != "false" }
    override suspend fun setHideCompleted(value: Boolean) = dao.upsertMeta(KEY, value.toString())
    override fun observeWeeklyTarget() = dao.observeMeta(WEEKLY_TARGET_KEY).map { it?.toIntOrNull()?.takeIf { target -> target > 0 } }
    override suspend fun setWeeklyTarget(value: Int?) = dao.upsertMeta(WEEKLY_TARGET_KEY, value?.toString().orEmpty())

    private companion object {
        const val KEY = "settings.board.hide_completed"
        const val WEEKLY_TARGET_KEY = "settings.weekly.target"
    }
}
