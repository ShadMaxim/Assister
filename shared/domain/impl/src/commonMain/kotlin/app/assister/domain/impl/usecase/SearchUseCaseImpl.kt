package app.assister.domain.impl.usecase

import app.assister.domain.api.repository.BoardRepository
import app.assister.domain.api.usecase.SearchUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

@ContributesBinding(AppScope::class)
class DefaultSearchUseCase(private val repository: BoardRepository) : SearchUseCase {
    override suspend fun invoke(query: String) = repository.search(query)
}
