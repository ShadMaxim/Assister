package app.assister.domain.impl.usecase

import app.assister.domain.api.model.SearchHit
import app.assister.domain.api.model.SearchQuery
import app.assister.domain.api.model.SearchResult
import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.SearchUseCase
import app.assister.domain.impl.week.WeekCalendar
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.datetime.TimeZone

/**
 * Обычный поиск скрывает архив и считает скрытые совпадения; с архивом активные идут раньше архивных
 * внутри каждой группы ранжирования. Область проекта — сам проект и его карточки, включая архив недель.
 */
@ContributesBinding(AppScope::class)
class DefaultSearchUseCase(private val repository: BoardRepository) : SearchUseCase {
    override suspend fun invoke(query: SearchQuery): SearchResult {
        val all = repository.search(query.text)
            .filter { hit ->
                query.projectId == null || when (hit) {
                    is SearchHit.ProjectHit -> hit.projectId == query.projectId
                    is SearchHit.CardHit -> hit.projectId == query.projectId
                }
            }
            .map { hit ->
                if (hit is SearchHit.CardHit && hit.archivedWeekStart != null) {
                    // Номер ISO-недели не зависит от пояса: понедельник уже дата.
                    hit.copy(archivedWeekNumber = WeekCalendar.periodOf(hit.archivedWeekStart!!, TimeZone.UTC).number)
                } else hit
            }
        val (archived, active) = all.partition { it.isArchived }
        val visible = (if (query.includeActive) active else emptyList()) + (if (query.includeArchive) archived else emptyList())
        val hidden = if (query.includeActive && !query.includeArchive) archived else emptyList()
        return SearchResult(
            hits = visible.sortedWith(compareBy({ it.matchRank }, { it.isArchived })),
            hiddenArchived = hidden.size,
            firstHidden = hidden.firstOrNull(),
        )
    }
}
