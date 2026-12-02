package app.assister.domain.api.repository

import kotlinx.coroutines.flow.Flow

/** Локальное предпочтение профиля для подсказок распознавателю. */
interface SpeechPreferencesRepository {
    fun observeContextEnabled(): Flow<Boolean>
    suspend fun setContextEnabled(enabled: Boolean)
}
