package app.assister.data.board

import app.assister.core.coroutines.AppDispatchers
import app.assister.core.database.dao.BoardDao
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.withContext

/**
 * Заполнение поискового индекса существующей базы (S02): при запуске, вне UI-потока, одной транзакцией.
 * Повторный запуск ничего не делает, пока не изменится версия нормализации `SearchText.VERSION`.
 */
@Inject
class SearchIndexer(private val dao: BoardDao, private val dispatchers: AppDispatchers) {
    suspend fun rebuildIfNeeded(): Boolean = withContext(dispatchers.io) { dao.rebuildSearchIndexIfNeeded() }
}
