package app.assister.domain.api.repository

import kotlinx.coroutines.flow.Flow

/** Локальные настройки доски текущего профиля. */
interface BoardPreferencesRepository {
    fun observeHideCompleted(): Flow<Boolean>
    suspend fun setHideCompleted(value: Boolean)
    fun observeWeeklyTarget(): Flow<Int?>
    suspend fun setWeeklyTarget(value: Int?)
}
