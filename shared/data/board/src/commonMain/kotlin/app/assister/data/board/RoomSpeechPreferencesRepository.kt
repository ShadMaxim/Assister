package app.assister.data.board

import app.assister.core.database.dao.BoardDao
import app.assister.domain.api.repository.SpeechPreferencesRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.map

/** Локальная настройка, не добавляется в журнал синхронизации. */
@ContributesBinding(AppScope::class)
class RoomSpeechPreferencesRepository(private val dao: BoardDao) : SpeechPreferencesRepository {
    override fun observeContextEnabled() = dao.observeMeta(KEY).map { it != "false" }
    override suspend fun setContextEnabled(enabled: Boolean) = dao.upsertMeta(KEY, enabled.toString())
    private companion object { const val KEY = "settings.speech.context_enabled" }
}
