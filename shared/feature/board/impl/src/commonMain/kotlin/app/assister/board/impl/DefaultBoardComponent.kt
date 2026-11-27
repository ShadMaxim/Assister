package app.assister.board.impl

import app.assister.board.api.BoardComponent
import app.assister.board.api.BoardIntent
import app.assister.board.api.BoardUiState
import app.assister.board.impl.mapper.BoardUiStateMapper
import app.assister.board.impl.store.BoardStore
import app.assister.board.impl.store.BoardStoreFactory
import app.assister.core.coroutines.AppDispatchers
import app.assister.core.decompose.componentScope
import app.assister.core.decompose.mapStateIn
import app.assister.domain.api.model.CardId
import app.assister.domain.api.model.ColumnId
import app.assister.domain.api.model.ProjectId
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.flow.StateFlow

@ContributesBinding(AppScope::class)
@AssistedFactory
interface DefaultBoardComponentFactory : BoardComponent.Factory {
    override fun invoke(componentContext: ComponentContext): DefaultBoardComponent
}

@AssistedInject
class DefaultBoardComponent(
    storeFactory: BoardStoreFactory,
    mapper: BoardUiStateMapper,
    dispatchers: AppDispatchers,
    @Assisted componentContext: ComponentContext,
) : BoardComponent,
    ComponentContext by componentContext {

    private val store: BoardStore = instanceKeeper.getStore { storeFactory.create() }

    override val uiState: StateFlow<BoardUiState> =
        store.mapStateIn(scope = componentScope(dispatchers), transform = mapper::map)

    override fun onIntent(intent: BoardIntent) {
        store.accept(intent.toStoreIntent())
    }

    private fun BoardIntent.toStoreIntent(): BoardStore.Intent =
        when (this) {
            is BoardIntent.SelectProject -> BoardStore.Intent.SelectProject(ProjectId(projectId))
            is BoardIntent.CreateProject -> BoardStore.Intent.CreateProject(name)
            is BoardIntent.AddColumn -> BoardStore.Intent.AddColumn(title)
            is BoardIntent.AddCard -> BoardStore.Intent.AddCard(ColumnId(columnId), title)
            is BoardIntent.SetCardDone -> BoardStore.Intent.SetCardDone(CardId(cardId), isDone)
        }
}
