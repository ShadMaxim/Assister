package app.assister.data.board.startup

import app.assister.core.startup.StartupOrder
import app.assister.core.startup.StartupStep
import app.assister.data.board.SearchIndexer
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet

/** Перестраивает поисковый индекс в фоне; при ошибке следующий запуск повторит перестройку. */
@ContributesIntoSet(AppScope::class)
class SearchIndexStep(private val indexer: SearchIndexer) : StartupStep {
    override val name = "Поисковый индекс"
    override val order = StartupOrder.SEARCH_INDEX
    override val runsInBackground = true

    override suspend fun run(): String = if (indexer.rebuildIfNeeded()) "перестроен" else "актуален"
}
